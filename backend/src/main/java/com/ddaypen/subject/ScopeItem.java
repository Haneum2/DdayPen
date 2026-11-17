package com.ddaypen.subject;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** 시험 범위 항목. 직접 입력하거나 AI 분석(F5) 확정 결과로 같은 구조로 들어온다. */
@Entity
@Table(name = "scope_items")
public class ScopeItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exam_id")
    private Exam exam;

    @Column(nullable = false, length = 50)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Importance importance;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Volume volume;

    @Column(nullable = false)
    private int position;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ScopeSource source;

    protected ScopeItem() {
    }

    ScopeItem(Exam exam) {
        this.exam = exam;
    }

    void update(String name, Importance importance, Volume volume, int position, ScopeSource source) {
        this.name = name;
        this.importance = importance;
        this.volume = volume;
        this.position = position;
        this.source = source;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Importance getImportance() {
        return importance;
    }

    public Volume getVolume() {
        return volume;
    }

    public int getPosition() {
        return position;
    }

    public ScopeSource getSource() {
        return source;
    }
}
