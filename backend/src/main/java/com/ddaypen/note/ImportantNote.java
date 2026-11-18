package com.ddaypen.note;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * 중요 정보 메모(F4)와 그 분석 결과(F5). 과목(subject_id)에 속하고, 주인은 과목의 주인이다.
 * 분석 결과는 확인 전(ANALYZED)에는 범위 항목·일정에 반영되지 않는다. 원문을 고치면 분석은 없던 것이 된다.
 */
@Entity
@Table(name = "important_notes")
public class ImportantNote {

    public enum Status {
        /** 분석 전 */
        NONE,
        /** 분석됨, 사용자 확인 전 */
        ANALYZED,
        /** 사용자가 확인해 범위 항목에 반영함 */
        CONFIRMED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "subject_id", nullable = false)
    private Long subjectId;

    @Column(nullable = false, length = 2000)
    private String content;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "analysis_status", nullable = false, length = 12)
    private Status analysisStatus = Status.NONE;

    @Enumerated(EnumType.STRING)
    @Column(name = "analysis_mode", length = 10)
    private NoteService.Mode analysisMode;

    @Column(name = "analysis_json", length = 20000)
    private String analysisJson;

    @Column(name = "analyzed_hash", length = 64)
    private String analyzedHash;

    private Instant analyzedAt;

    private Instant confirmedAt;

    protected ImportantNote() {
    }

    ImportantNote(Long subjectId, String content) {
        this.subjectId = subjectId;
        this.content = content;
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }

    /** 원문이 바뀌면 분석은 없던 것이 된다(근거 문장이 맞지 않으므로) */
    void edit(String content) {
        if (!content.equals(this.content)) {
            this.content = content;
            clearAnalysis();
        }
        this.updatedAt = Instant.now();
    }

    void recordAnalysis(NoteService.Mode mode, String json, String hash) {
        this.analysisStatus = Status.ANALYZED;
        this.analysisMode = mode;
        this.analysisJson = json;
        this.analyzedHash = hash;
        this.analyzedAt = Instant.now();
        this.confirmedAt = null;
    }

    void confirm() {
        this.analysisStatus = Status.CONFIRMED;
        this.confirmedAt = Instant.now();
    }

    private void clearAnalysis() {
        this.analysisStatus = Status.NONE;
        this.analysisMode = null;
        this.analysisJson = null;
        this.analyzedHash = null;
        this.analyzedAt = null;
        this.confirmedAt = null;
    }

    public Long getId() {
        return id;
    }

    public Long getSubjectId() {
        return subjectId;
    }

    public String getContent() {
        return content;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Status getAnalysisStatus() {
        return analysisStatus;
    }

    public NoteService.Mode getAnalysisMode() {
        return analysisMode;
    }

    String getAnalysisJson() {
        return analysisJson;
    }

    String getAnalyzedHash() {
        return analyzedHash;
    }

    public Instant getAnalyzedAt() {
        return analyzedAt;
    }

    public Instant getConfirmedAt() {
        return confirmedAt;
    }
}
