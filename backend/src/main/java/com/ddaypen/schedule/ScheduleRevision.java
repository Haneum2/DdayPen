package com.ddaypen.schedule;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 일정 재조정 이력(F8, PRD 섹션 10). 사용자가 미리보기를 수락할 때만 한 줄 생기고, 이후 고치지 않는다.
 * 처음 만든 일정도 사유 INITIAL로 남겨 다음 변경 감지의 기준(baseline)으로 쓴다.
 * planStart: 이 재조정이 다시 나눈 첫날. 그 전 날짜의 못 한 항목은 이미 이 재조정에 반영됐다.
 */
@Entity
@Table(name = "schedule_revisions")
public class ScheduleRevision {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(name = "plan_start", nullable = false)
    private LocalDate planStart;

    /** 쉼표로 이은 사유 코드(INITIAL, REQUEST, MISSED, EXAM_DATE, SCOPE, SUBJECT, STUDY_TIME) */
    @Column(nullable = false, length = 200)
    private String reasonCodes;

    @Column(nullable = false, length = 500)
    private String summary;

    @Column(name = "before_json", nullable = false, columnDefinition = "TEXT")
    private String beforeJson;

    @Column(name = "after_json", nullable = false, columnDefinition = "TEXT")
    private String afterJson;

    @Column(name = "baseline_json", nullable = false, columnDefinition = "TEXT")
    private String baselineJson;

    protected ScheduleRevision() {
    }

    ScheduleRevision(Long userId, Instant createdAt, LocalDate planStart, String reasonCodes, String summary,
            String beforeJson, String afterJson, String baselineJson) {
        this.userId = userId;
        this.createdAt = createdAt;
        this.planStart = planStart;
        this.reasonCodes = reasonCodes;
        this.summary = summary.length() > 500 ? summary.substring(0, 500) : summary;
        this.beforeJson = beforeJson;
        this.afterJson = afterJson;
        this.baselineJson = baselineJson;
    }

    public Long getId() {
        return id;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public LocalDate getPlanStart() {
        return planStart;
    }

    public String getReasonCodes() {
        return reasonCodes;
    }

    public String getSummary() {
        return summary;
    }

    public String getBeforeJson() {
        return beforeJson;
    }

    public String getAfterJson() {
        return afterJson;
    }

    public String getBaselineJson() {
        return baselineJson;
    }
}
