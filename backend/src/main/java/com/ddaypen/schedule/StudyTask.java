package com.ddaypen.schedule;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * 일정 항목. 과목(subject_id)과 범위 항목(scope_item_id, 총정리와 "범위 전체"는 없음)에 속한다.
 * date가 null이면 시간이 모자라 배치하지 못한 항목이다(R9). 관계는 DB 외래 키로 두고 여기서는 id만 든다.
 */
@Entity
@Table(name = "study_tasks")
public class StudyTask {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "subject_id", nullable = false)
    private Long subjectId;

    @Column(name = "scope_item_id")
    private Long scopeItemId;

    @Column(name = "task_date")
    private LocalDate date;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TaskKind kind;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(nullable = false)
    private int minutes;

    @Column(nullable = false, length = 20)
    private String reasonCode;

    @Column(nullable = false, length = 200)
    private String reasonText;

    /** AI가 쓴 학습 내용 문구(단계 B). AI를 못 썼으면 null(제목·이유는 규칙 문구) */
    @Column(length = 100)
    private String detail;

    @Column(nullable = false)
    private boolean done;

    @Column(nullable = false)
    private boolean locked;

    protected StudyTask() {
    }

    /** 규칙 이유 문장. 재조정으로 새로 오거나 옮겨진 항목이면 "다시 배치 · "를 앞에 붙인다(AI를 못 쓸 때의 변경 이유) */
    static String ruleReason(ScheduleEngine.Task t, boolean changed) {
        return changed ? "다시 배치 · " + t.reason().text() : t.reason().text();
    }

    /** phrase가 있으면 AI 문구와 이유를, 없으면 규칙 문구를 쓴다. 제목은 규칙 제목("3장 학습 (1/2)") 그대로 */
    StudyTask(ScheduleEngine.Task t, TaskPhraser.Phrase phrase, boolean changed) {
        this.subjectId = t.subjectId();
        this.scopeItemId = t.scopeItemId();
        this.date = t.date();
        this.kind = t.kind();
        this.title = t.title();
        this.minutes = t.minutes();
        this.reasonCode = t.reason().code();
        this.reasonText = phrase == null ? ruleReason(t, changed) : phrase.reason();
        this.detail = phrase == null ? null : phrase.detail();
    }

    ScheduleEngine.ExistingTask toExisting() {
        return new ScheduleEngine.ExistingTask(subjectId, scopeItemId, kind, date, minutes, done, locked,
                "EXTRA_REVIEW".equals(reasonCode));
    }

    void setDone(boolean done) {
        this.done = done;
    }

    void setLocked(boolean locked) {
        this.locked = locked;
    }

    public Long getId() {
        return id;
    }

    public Long getSubjectId() {
        return subjectId;
    }

    public Long getScopeItemId() {
        return scopeItemId;
    }

    public LocalDate getDate() {
        return date;
    }

    public TaskKind getKind() {
        return kind;
    }

    public String getTitle() {
        return title;
    }

    public int getMinutes() {
        return minutes;
    }

    public String getReasonCode() {
        return reasonCode;
    }

    public String getReasonText() {
        return reasonText;
    }

    public String getDetail() {
        return detail;
    }

    public boolean isDone() {
        return done;
    }

    public boolean isLocked() {
        return locked;
    }
}
