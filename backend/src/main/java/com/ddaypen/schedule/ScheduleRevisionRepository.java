package com.ddaypen.schedule;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface ScheduleRevisionRepository extends JpaRepository<ScheduleRevision, Long> {

    /** 마지막으로 수락한 일정(다음 변경 감지의 기준) */
    Optional<ScheduleRevision> findTopByUserIdOrderByIdDesc(Long userId);
}
