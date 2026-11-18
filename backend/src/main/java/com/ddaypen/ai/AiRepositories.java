package com.ddaypen.ai;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** 키·기록 조회는 항상 userId로 건다(남의 데이터는 볼 수 없다) */
interface UserAiKeyRepository extends JpaRepository<UserAiKey, Long> {

    Optional<UserAiKey> findByUserId(Long userId);

    void deleteByUserId(Long userId);
}

interface AiUsageLogRepository extends JpaRepository<AiUsageLog, Long> {

    /** 하루 한도: 서비스 키로 성공한 호출 수 */
    @Query("select count(l) from AiUsageLog l where l.userId = :userId and l.feature = :feature"
            + " and l.keySource = com.ddaypen.ai.AiUsageLog.KeySource.SERVICE and l.success = true"
            + " and l.createdAt >= :from and l.createdAt < :to")
    long countServiceCalls(Long userId, AiFeature feature, Instant from, Instant to);

    /** 서비스 전체 일일·월 상한: 서비스 키로 성공한 호출 수(모든 사용자) */
    @Query("select count(l) from AiUsageLog l where l.keySource = com.ddaypen.ai.AiUsageLog.KeySource.SERVICE"
            + " and l.success = true and l.createdAt >= :from and l.createdAt < :to")
    long countAllServiceCalls(Instant from, Instant to);

    /** 월 예산: 서비스 키 호출의 추정 비용 합(모든 사용자) */
    @Query("select coalesce(sum(l.costKrw), 0) from AiUsageLog l"
            + " where l.keySource = com.ddaypen.ai.AiUsageLog.KeySource.SERVICE"
            + " and l.createdAt >= :from and l.createdAt < :to")
    BigDecimal sumServiceCost(Instant from, Instant to);
}
