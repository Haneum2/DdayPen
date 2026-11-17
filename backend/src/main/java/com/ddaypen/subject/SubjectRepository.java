package com.ddaypen.subject;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** 모든 조회는 userId 조건을 함께 건다: 다른 사용자의 과목은 "없는 것"과 같다. */
interface SubjectRepository extends JpaRepository<Subject, Long> {

    @Query("select s from Subject s left join fetch s.exam e left join fetch e.scopeItems where s.user.id = :userId")
    List<Subject> findAllByUserId(Long userId);

    @Query("select s from Subject s left join fetch s.exam e left join fetch e.scopeItems where s.id = :id and s.user.id = :userId")
    Optional<Subject> findByIdAndUserId(Long id, Long userId);

    @Query("select s.color from Subject s where s.user.id = :userId")
    List<Integer> findColorsByUserId(Long userId);

    @Query("select count(s) > 0 from Subject s where s.user.id = :userId and s.name = :name and (:excludeId is null or s.id <> :excludeId)")
    boolean existsName(Long userId, String name, Long excludeId);
}
