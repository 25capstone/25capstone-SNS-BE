// src/main/java/com/sns/backend/entity/Schedule.java
package com.sns.backend.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;
import java.util.stream.Collectors;

@Entity
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor @Builder
@Table(name = "schedule")
public class Schedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "schedule_id")
    private Long scheduleId;

    // 🔴 사용자 연관 추가(필수) → insert 시 user_id 포함되게 함
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false,
            foreignKey = @ForeignKey(name = "schedule_ibfk_user"))
    private User user;

    // DB 컬럼명이 "date"라서 혼동 피하려고 필드명은 scheduledDate
    @Column(name = "date", nullable = false)
    private LocalDate scheduledDate;

    @Column(name = "title", length = 100, nullable = false)
    private String title;

    @Column(name = "content", length = 255)
    private String content;

    // 일정 시작 시간 (옵션)
    @Column(name = "start_time")
    private LocalTime startTime;

    // 일정-장소 목록
    @OneToMany(mappedBy = "schedule", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("orderNum ASC, id ASC")
    @Builder.Default
    private List<SchedulePlace> places = new ArrayList<>();

    /* ========== 편의 메서드 ========== */

    /** 스케줄에 장소 추가 (양방향 연관 고정) */
    public void addPlace(SchedulePlace sp) {
        if (sp == null) return;
        places.add(sp);
        sp.setSchedule(this);
    }

    /** 스케줄에서 모든 장소 제거 (양방향 연관 해제) */
    public void clearPlaces() {
        for (SchedulePlace sp : places) {
            sp.setSchedule(null);
        }
        places.clear();
    }

    /** 정렬된 장소 리스트 반환 (읽기용) */
    public List<SchedulePlace> getPlacesOrdered() {
        if (places == null || places.isEmpty()) return Collections.emptyList();
        return places.stream()
                .filter(Objects::nonNull)
                .sorted(Comparator
                        .comparing(SchedulePlace::getOrderNum, Comparator.nullsLast(Integer::compareTo))
                        .thenComparing(SchedulePlace::getId, Comparator.nullsLast(Long::compareTo)))
                .collect(Collectors.toUnmodifiableList());
    }
}
