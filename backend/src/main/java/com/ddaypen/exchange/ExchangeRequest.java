package com.ddaypen.exchange;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 발급한 요청 ID. 사용자·작업 대상(메모)에 묶이고, 만료 시각이 있으며, 성공한 가져오기는 한 번뿐이다.
 * 프롬프트와 붙여 넣은 원문은 저장하지 않는다(입력 지문만).
 */
@Entity
@Table(name = "exchange_requests")
public class ExchangeRequest {

    @Id
    @Column(length = 20)
    private String id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false, length = 20)
    private String kind;

    @Column(name = "target_id", nullable = false)
    private Long targetId;

    @Column(nullable = false, length = 64)
    private String fingerprint;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant expiresAt;

    private Instant usedAt;

    protected ExchangeRequest() {
    }

    ExchangeRequest(String id, Long userId, String kind, Long targetId, String fingerprint, Instant createdAt,
            Instant expiresAt) {
        this.id = id;
        this.userId = userId;
        this.kind = kind;
        this.targetId = targetId;
        this.fingerprint = fingerprint;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    void markUsed(Instant now) {
        this.usedAt = now;
    }

    String getId() {
        return id;
    }

    String getKind() {
        return kind;
    }

    Long getTargetId() {
        return targetId;
    }

    String getFingerprint() {
        return fingerprint;
    }

    Instant getExpiresAt() {
        return expiresAt;
    }

    Instant getUsedAt() {
        return usedAt;
    }
}

/** 조회는 항상 userId로 건다: 남의 요청 ID는 없는 것과 같다 */
interface ExchangeRequestRepository extends JpaRepository<ExchangeRequest, String> {

    Optional<ExchangeRequest> findByIdAndUserId(String id, Long userId);

    void deleteByExpiresAtBefore(Instant time);
}
