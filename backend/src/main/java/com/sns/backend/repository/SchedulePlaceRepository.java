// src/main/java/com/sns/backend/repository/SchedulePlaceRepository.java
package com.sns.backend.repository;

import com.sns.backend.entity.SchedulePlace;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SchedulePlaceRepository extends JpaRepository<SchedulePlace, Long> {

    /** 스케줄에 속한 장소들 순서대로 */
    List<SchedulePlace> findBySchedule_ScheduleIdOrderByOrderNumAsc(Long scheduleId);

    /** 스케줄 수정 시 전량 교체 전략에 사용 */
    void deleteBySchedule_ScheduleId(Long scheduleId);
}
