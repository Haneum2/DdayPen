package com.ddaypen.note;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** 중요 정보 메모(F4). 과목(subject_id)에 속하고, 주인은 과목의 주인이다 */
@Entity
@Table(name = "important_notes")
public class ImportantNote {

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

    protected ImportantNote() {
    }

    ImportantNote(Long subjectId, String content) {
        this.subjectId = subjectId;
        this.content = content;
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }

    void edit(String content) {
        this.content = content;
        this.updatedAt = Instant.now();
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
}
