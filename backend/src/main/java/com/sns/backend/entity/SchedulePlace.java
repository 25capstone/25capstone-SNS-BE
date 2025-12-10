package com.sns.backend.entity;

import jakarta.persistence.*;
import lombok.*;

// SchedulePlace.java
@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Table(name = "schedule_place")
public class SchedulePlace {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "schedule_id", nullable = false)
    private Schedule schedule;

    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "place_id", nullable = false)
    private Place place;

    @Column(name = "order_num", nullable = false)
    private Integer orderNum;

    // ✅ 소요시간(분)
    @Column(name = "duration_minutes")
    private Integer durationMinutes;

    // ✅ (선택) 이미지 연동
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "image_id")
    private Image image;
}
