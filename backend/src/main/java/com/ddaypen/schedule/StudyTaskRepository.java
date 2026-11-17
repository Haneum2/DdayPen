package com.ddaypen.schedule;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** 모든 조회는 과목 주인(userId) 조건을 건다: 다른 사용자의 항목은 "없는 것"과 같다. */
interface StudyTaskRepository extends JpaRepository<StudyTask, Long> {

    String MINE = "t.subjectId in (select s.id from Subject s where s.user.id = :userId)";

    @Query("select t from StudyTask t where " + MINE + " order by t.date asc nulls last, t.id")
    List<StudyTask> findAllByUserId(Long userId);

    @Query("select t from StudyTask t where t.id = :id and " + MINE)
    Optional<StudyTask> findByIdAndUserId(Long id, Long userId);

    /** 다시 만들 때 바뀌는 항목: 기준일 이후(또는 날짜 없음)이면서 완료·고정이 아닌 것. 지난 기록은 남긴다. */
    @Modifying
    @Query("delete from StudyTask t where " + MINE
            + " and t.done = false and t.locked = false and (t.date is null or t.date >= :start)")
    void deleteReplaceable(Long userId, LocalDate start);
}
