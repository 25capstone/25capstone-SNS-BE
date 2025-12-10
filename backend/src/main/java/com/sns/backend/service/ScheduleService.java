// src/main/java/com/sns/backend/service/ScheduleService.java
package com.sns.backend.service;

import com.sns.backend.dto.ScheduleDTO;
import com.sns.backend.entity.Place;
import com.sns.backend.entity.Schedule;
import com.sns.backend.entity.SchedulePlace;
import com.sns.backend.entity.User;
import com.sns.backend.repository.PlaceRepository;
import com.sns.backend.repository.SchedulePlaceRepository;
import com.sns.backend.repository.ScheduleRepository;
import com.sns.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class ScheduleService {

    private final ScheduleRepository scheduleRepository;
    private final SchedulePlaceRepository schedulePlaceRepository;
    private final PlaceRepository placeRepository;
    private final UserRepository userRepository;

    /* ================== CREATE ================== */
    @Transactional
    public Schedule create(ScheduleDTO.Request dto, Long userId) {
        if (dto.getDate() == null) {
            throw new IllegalArgumentException("date는 필수입니다.");
        }

        User me = userRepository.getReferenceById(userId);

        Schedule schedule = Schedule.builder()
                // calendarId 제거
                .user(me)                         // FK: user_id
                .scheduledDate(dto.getDate())
                .title(dto.getTitle())
                .content(dto.getContent())
                .startTime(dto.getStartTime())
                .build();

        schedule = scheduleRepository.save(schedule);

        // 장소 저장
        if (dto.getPlaces() != null && !dto.getPlaces().isEmpty()) {
            int idx = 0;
            for (ScheduleDTO.PlaceParam ref : dto.getPlaces()) {
                if (ref == null) continue;

                Place place = resolvePlace(ref);
                int order = (ref.getOrderNum() != null) ? ref.getOrderNum() : idx;

                SchedulePlace sp = SchedulePlace.builder()
                        .schedule(schedule)
                        .place(place)
                        .orderNum(order)
                        .durationMinutes(ref.getDurationMinutes())
                        .build();

                schedule.addPlace(sp);
                idx++;
            }
        }

        return scheduleRepository.findWithPlacesByScheduleId(schedule.getScheduleId())
                .orElse(schedule);
    }

    /* ================== READ (단건) ================== */
    @Transactional(readOnly = true)
    public Schedule get(Long scheduleId) {
        // 공개 API라면 그대로 두고, 본인 소유만 허용하려면 getForUser를 컨트롤러에서 쓰도록 해.
        return scheduleRepository.findWithPlacesByScheduleId(scheduleId)
                .orElseThrow(() -> new IllegalArgumentException("Schedule not found"));
    }

    /* ================== READ (단건, 본인 소유 검증) ================== */
    @Transactional(readOnly = true)
    public Schedule getForUser(Long scheduleId, Long userId) {
        Schedule s = scheduleRepository.findWithPlacesByScheduleId(scheduleId)
                .orElseThrow(() -> new IllegalArgumentException("Schedule not found"));
        if (!s.getUser().getUserId().equals(userId)) {
            throw new org.springframework.security.access.AccessDeniedException("schedule owner mismatch");
        }
        return s;
    }

    /* ========== LIST by USER (기간 선택) ========== */
    @Transactional(readOnly = true)
    public List<Schedule> listForUser(Long userId, LocalDate start, LocalDate end) {
        LocalDate s = (start != null) ? start : LocalDate.now();
        LocalDate e = (end != null) ? end : s;

        // 🔽 레포지토리에 아래 메서드가 필요합니다:
        // List<Schedule> findByUser_UserIdAndScheduledDateBetweenOrderByScheduledDateAscStartTimeAsc(Long userId, LocalDate start, LocalDate end);
        return scheduleRepository.findByUser_UserIdAndScheduledDateBetweenOrderByScheduledDateAscStartTimeAsc(
                userId, s, e
        );
    }

    /* ================== UPDATE ================== */
    @Transactional
    public Schedule update(Long scheduleId, ScheduleDTO.Request dto, Long userId) {
        Schedule s = scheduleRepository.findWithPlacesByScheduleId(scheduleId)
                .orElseThrow(() -> new IllegalArgumentException("Schedule not found"));

        // 소유자 검증
        if (!s.getUser().getUserId().equals(userId)) {
            throw new org.springframework.security.access.AccessDeniedException("schedule owner mismatch");
        }

        // calendarId 관련 로직 제거
        if (dto.getDate() != null) s.setScheduledDate(dto.getDate());
        if (dto.getTitle() != null) s.setTitle(dto.getTitle());
        if (dto.getContent() != null) s.setContent(dto.getContent());
        if (dto.getStartTime() != null) s.setStartTime(dto.getStartTime());

        // 장소 전량 교체
        s.clearPlaces();
        schedulePlaceRepository.deleteBySchedule_ScheduleId(scheduleId);

        if (dto.getPlaces() != null && !dto.getPlaces().isEmpty()) {
            var refs = dto.getPlaces().stream()
                    .sorted(Comparator.comparing(p -> p.getOrderNum() == null ? Integer.MAX_VALUE : p.getOrderNum()))
                    .toList();

            int idx = 0;
            for (ScheduleDTO.PlaceParam ref : refs) {
                if (ref == null) continue;

                Place place = resolvePlace(ref);
                int order = (ref.getOrderNum() != null) ? ref.getOrderNum() : idx;

                SchedulePlace sp = SchedulePlace.builder()
                        .schedule(s)
                        .place(place)
                        .orderNum(order)
                        .durationMinutes(ref.getDurationMinutes())
                        .build();

                s.addPlace(sp);
                idx++;
            }
        }

        return scheduleRepository.findWithPlacesByScheduleId(scheduleId)
                .orElse(s);
    }

    /* ================== DELETE ================== */
    @Transactional
    public void delete(Long scheduleId, Long userId) {
        Schedule s = scheduleRepository.findById(scheduleId)
                .orElseThrow(() -> new IllegalArgumentException("Schedule not found"));

        // 소유자 검증
        if (!s.getUser().getUserId().equals(userId)) {
            throw new org.springframework.security.access.AccessDeniedException("schedule owner mismatch");
        }

        scheduleRepository.deleteById(scheduleId);
    }

    /* ================== Helpers ================== */

    // src/main/java/com/sns/backend/service/ScheduleService.java

    private Place resolvePlace(ScheduleDTO.PlaceParam ref) {
        // 1) placeId 우선
        if (ref.getPlaceId() != null) {
            return placeRepository.findById(ref.getPlaceId())
                    .orElseThrow(() -> new IllegalArgumentException("Place not found: " + ref.getPlaceId()));
        }

        // 2) 좌표가 있으면 기존 로직 그대로 (provider+id → 근접좌표 → 생성)
        if (ref.getLat() != null && ref.getLng() != null) {
            return upsertPlaceByLatLng(
                    ref.getLat(), ref.getLng(),
                    ref.getName(), ref.getAddress(),
                    ref.getProvider(), ref.getProviderPlaceId()
            );
        }

        // 3) ★ 좌표도 placeId도 없을 때: 이름/주소/프로바이더ID 기반으로 upsert
        //    - provider+id가 있으면 그걸로 우선 매칭
        Place.Provider providerEnum = parseProvider(ref.getProvider());

        if (providerEnum != null && ref.getProviderPlaceId() != null && !ref.getProviderPlaceId().isBlank()) {
            var byKey = placeRepository.findByProviderAndProviderPlaceId(providerEnum, ref.getProviderPlaceId());
            if (byKey.isPresent()) return byKey.get();
        }

        // 이름/주소 정규화
        String normName = normalize(ref.getName());
        String normAddr = normalize(ref.getAddress());

        if (normName == null && normAddr == null) {
            // 진짜로 아무 정보도 없다면 거절
            throw new IllegalArgumentException("장소 식별 정보가 없습니다. (name 또는 providerPlaceId 또는 lat/lng 필요)");
        }

        // 이름+주소로 1차 검색
        if (normName != null && normAddr != null) {
            var byNameAddr = placeRepository.findFirstByNameIgnoreCaseAndAddressIgnoreCase(normName, normAddr);
            if (byNameAddr.isPresent()) return byNameAddr.get();
        }

        // 이름만으로 2차 검색
        if (normName != null) {
            var byName = placeRepository.findFirstByNameIgnoreCase(normName);
            if (byName.isPresent()) return byName.get();
        }

        // 없으면 새로 생성 (lat/lng 없이)
        return placeRepository.save(Place.builder()
                .name(normName != null ? normName : "일정 장소")
                .address(normAddr) // null 허용
                .lat(null)         // 좌표 없음
                .lng(null)
                .provider(providerEnum)                 // null 허용
                .providerPlaceId(ref.getProviderPlaceId())
                .build());
    }

    private Place.Provider parseProvider(String provider) {
        if (provider == null || provider.isBlank()) return null;
        try {
            return Place.Provider.valueOf(provider.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignore) {
            return null;
        }
    }

    private String normalize(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }


    // provider+id > 좌표 근접(~20m) > 신규 생성
    private Place upsertPlaceByLatLng(double lat, double lng, String name, String address,
                                      String provider, String providerPlaceId) {
        Place.Provider providerEnum = null;
        if (provider != null && !provider.isBlank()) {
            try {
                providerEnum = Place.Provider.valueOf(provider.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignore) { /* invalid provider string -> null */ }
        }

        if (providerEnum != null && providerPlaceId != null && !providerPlaceId.isBlank()) {
            var byKey = placeRepository.findByProviderAndProviderPlaceId(providerEnum, providerPlaceId);
            if (byKey.isPresent()) return byKey.get();
        }

        var nearby = placeRepository.findFirstByLatBetweenAndLngBetween(
                lat - 0.0002, lat + 0.0002, lng - 0.0002, lng + 0.0002
        );
        if (nearby.isPresent()) return nearby.get();

        return placeRepository.save(Place.builder()
                .name((name == null || name.isBlank()) ? "일정 장소" : name.trim())
                .address((address == null || address.isBlank()) ? null : address.trim())
                .lat(lat)
                .lng(lng)
                .provider(providerEnum)
                .providerPlaceId(providerPlaceId)
                .build());
    }
}
