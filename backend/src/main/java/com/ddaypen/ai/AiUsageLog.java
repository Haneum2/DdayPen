package com.ddaypen.ai;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

/** AI 호출 1건의 기록. 입력·출력 원문은 담지 않는다(필드 자체가 없다) */
@Entity
@Table(name = "ai_usage_logs")
public class AiUsageLog {

    /** 어느 키로 불렀는지: 서비스 기본 AI / 사용자 본인 키 */
    public enum KeySource {
        SERVICE,
        USER
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private AiFeature feature;

    @Enumerated(EnumType.STRING)
    @Column(name = "key_source", nullable = false, length = 10)
    private KeySource keySource;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AiProvider.Type provider;

    @Column(nullable = false, length = 60)
    private String model;

    private Long inputTokens;

    private Long outputTokens;

    @Column(nullable = false)
    private long durationMs;

    @Column(nullable = false)
    private boolean success;

    @Column(length = 40)
    private String errorCode;

    @Column(name = "cost_krw", nullable = false, precision = 14, scale = 4)
    private BigDecimal costKrw;

    /** 공급자가 알려 준 실제 비용(USD). 게이트웨이 billing이 없으면 null */
    @Column(name = "cost_usd", precision = 14, scale = 8)
    private BigDecimal costUsd;

    /** 게이트웨이가 차감한 크레딧(소수 4자리). 없으면 null */
    @Column(name = "deducted_credit", precision = 14, scale = 4)
    private BigDecimal deductedCredit;

    @Column(nullable = false)
    private Instant createdAt;

    protected AiUsageLog() {
    }

    AiUsageLog(Long userId, AiFeature feature, KeySource keySource, AiProvider.Type provider, String model,
            Long inputTokens, Long outputTokens, long durationMs, boolean success, String errorCode,
            BigDecimal costKrw, BigDecimal costUsd, BigDecimal deductedCredit, Instant createdAt) {
        this.userId = userId;
        this.feature = feature;
        this.keySource = keySource;
        this.provider = provider;
        this.model = model;
        this.inputTokens = inputTokens;
        this.outputTokens = outputTokens;
        this.durationMs = durationMs;
        this.success = success;
        this.errorCode = errorCode;
        this.costKrw = costKrw;
        this.costUsd = costUsd;
        this.deductedCredit = deductedCredit;
        this.createdAt = createdAt;
    }

    public Long getUserId() {
        return userId;
    }

    public AiFeature getFeature() {
        return feature;
    }

    public KeySource getKeySource() {
        return keySource;
    }

    public Long getInputTokens() {
        return inputTokens;
    }

    public Long getOutputTokens() {
        return outputTokens;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public boolean isSuccess() {
        return success;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public BigDecimal getCostKrw() {
        return costKrw;
    }

    public BigDecimal getCostUsd() {
        return costUsd;
    }

    public BigDecimal getDeductedCredit() {
        return deductedCredit;
    }
}
