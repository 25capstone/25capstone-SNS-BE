// src/main/java/com/sns/backend/dto/ScheduleDTO.java
package com.sns.backend.dto;

import com.sns.backend.entity.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

public class ScheduleDTO {

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class Request {
        private LocalDate date;
        private String title;
        private String content;
        private LocalTime startTime;          // 선택
        private List<PlaceParam> places;      // 다건 장소 입력

        /** DTO → 엔티티 (user는 JWT에서 주입) */
        public Schedule toEntity(User user) {
            return Schedule.builder()
                    .user(user)                     // 🔴 JWT에서 주입
                    .scheduledDate(date)            // DTO.date -> Entity.scheduledDate
                    .title(title)
                    .content(content)
                    .startTime(startTime)
                    .build();
        }

        /**
         * 스케줄-장소 매핑 생성
         * - placeId가 있으면 레퍼런스(resolvePlaceById.apply) 사용
         * - placeId가 없으면 lat/lng 등으로 임시 Place를 구성(필요 시 cascade 조건 충족해야 저장됨)
         * - orderNum이 null이면 리스트 인덱스로 자동 부여
         */
        public List<SchedulePlace> toSchedulePlaces(
                Schedule schedule,
                Function<Long, Place> resolvePlaceById
        ) {
            if (places == null || places.isEmpty()) return Collections.emptyList();

            List<SchedulePlace> result = new ArrayList<>(places.size());
            for (int i = 0; i < places.size(); i++) {
                PlaceParam pp = places.get(i);
                Integer ord = (pp.getOrderNum() != null) ? pp.getOrderNum() : i;

                Place place;
                if (pp.getPlaceId() != null) {
                    // 기존 장소 참조
                    place = resolvePlaceById.apply(pp.getPlaceId());
                    if (place == null) {
                        throw new IllegalArgumentException("존재하지 않는 placeId: " + pp.getPlaceId());
                    }
                } else {
                    // 좌표 기반 신규 Place 구성 (※ SchedulePlace.place에 cascade=PERSIST 필요)
                    place = Place.builder()
                            .name(pp.getName())
                            .address(pp.getAddress())
                            .lat(pp.getLat())
                            .lng(pp.getLng())
                            .provider(Place.Provider.safeValueOf(pp.getProvider())) // 예: enum 변환 유틸
                            .providerPlaceId(pp.getProviderPlaceId())
                            .build();
                }

                SchedulePlace sp = SchedulePlace.builder()
                        .schedule(schedule)             // 양방향 고정
                        .place(place)
                        .orderNum(ord)
                        .durationMinutes(pp.getDurationMinutes())
                        .build();

                schedule.addPlace(sp);                  // 편의 메서드 사용 (양방향)
                result.add(sp);
            }
            // 정렬된 상태로 정리(선택)
            return result.stream()
                    .sorted(Comparator
                            .comparing(SchedulePlace::getOrderNum, Comparator.nullsLast(Integer::compareTo))
                            .thenComparing(SchedulePlace::getId, Comparator.nullsLast(Long::compareTo)))
                    .collect(Collectors.toList());
        }
    }

    /** 장소 입력 파라미터 (이미지 제거, duration만 유지) */
    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class PlaceParam {
        private Long placeId;                 // 기존 Place 참조 시 사용 (있으면 lat/lng 무시)
        private Double lat;                   // 수동 좌표 입력 (placeId 없을 때 권장)
        private Double lng;
        private String name;                  // 표시명
        private String address;               // 주소(옵션)
        private String provider;              // "KAKAO" | "NAVER" ...
        private String providerPlaceId;       // 외부 place id
        private Integer orderNum;             // 순서(없으면 서버에서 인덱스)
        private Integer durationMinutes;      // 장소별 소요시간(분)
    }

    /** 응답용 장소 아이템 (이미지 제거) */
    @Getter @Builder
    public static class PlaceItem {
        private final Long id;                // schedule_place PK
        private final Integer orderNum;
        private final Long placeId;
        private final String name;
        private final String address;
        private final Double lat;
        private final Double lng;
        private final String provider;
        private final String providerPlaceId;
        private final Integer durationMinutes;

        public static PlaceItem of(SchedulePlace sp) {
            Place p = sp.getPlace();
            return PlaceItem.builder()
                    .id(sp.getId())
                    .orderNum(sp.getOrderNum())
                    .placeId(p == null ? null : p.getPlaceId())
                    .name(p == null ? null : p.getName())
                    .address(p == null ? null : p.getAddress())
                    .lat(p == null ? null : p.getLat())
                    .lng(p == null ? null : p.getLng())
                    .provider(p == null || p.getProvider() == null ? null : p.getProvider().name())
                    .providerPlaceId(p == null ? null : p.getProviderPlaceId())
                    .durationMinutes(sp.getDurationMinutes())
                    .build();
        }
    }

    @Getter @Builder
    public static class Response {
        private final Long scheduleId;
        private final LocalDate date;
        private final String title;
        private final String content;
        private final LocalTime startTime;
        private final List<PlaceItem> places;

        public static Response from(Schedule s) {
            List<PlaceItem> items =
                    (s.getPlaces() == null ? Collections.<PlaceItem>emptyList()
                            : s.getPlacesOrdered().stream()
                            .filter(Objects::nonNull)
                            .map(PlaceItem::of)
                            .toList());
            return Response.builder()
                    .scheduleId(s.getScheduleId())
                    .date(s.getScheduledDate())   // 🔸 엔티티 필드명 매핑 주의
                    .title(s.getTitle())
                    .content(s.getContent())
                    .startTime(s.getStartTime())
                    .places(items)
                    .build();
        }
    }

    /* ===== 선택: Provider 문자열을 enum으로 안전 변환하기 위한 유틸 ===== */
    public static class PlaceMapperSupport {
        public static Place.Provider safeValueOf(String name) {
            return Place.Provider.safeValueOf(name);
        }
    }
}
