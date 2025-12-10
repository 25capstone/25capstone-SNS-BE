// src/main/java/com/sns/backend/repository/ScheduleRepository.java
package com.sns.backend.repository;

import com.sns.backend.entity.Schedule;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ScheduleRepository extends JpaRepository<Schedule, Long> {

    /** 특정 유저의 모든 일정 (날짜 오름차순) */
    List<Schedule> findByUser_UserIdOrderByScheduledDateAsc(Long userId);

    /** 특정 유저의 날짜 범위 조회 + 정렬(날짜 asc, 시작시각 asc) */
    List<Schedule> findByUser_UserIdAndScheduledDateBetweenOrderByScheduledDateAscStartTimeAsc(
            Long userId, LocalDate start, LocalDate end
    );

    /** 특정 유저의 단일 날짜 조회 (편의 메서드) */
    default List<Schedule> findByUser_UserIdAndScheduledDate(Long userId, LocalDate date) {
        return findByUser_UserIdAndScheduledDateBetweenOrderByScheduledDateAscStartTimeAsc(userId, date, date);
    }

    /** 단건 상세 조회 시 장소까지 즉시 로딩 */
    @EntityGraph(attributePaths = {"places", "places.place"})
    Optional<Schedule> findWithPlacesByScheduleId(Long scheduleId);
}
