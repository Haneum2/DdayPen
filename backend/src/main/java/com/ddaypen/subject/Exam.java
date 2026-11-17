package com.ddaypen.subject;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "exams")
public class Exam {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(optional = false)
    @JoinColumn(name = "subject_id", unique = true)
    private Subject subject;

    @Column(name = "exam_date", nullable = false)
    private LocalDate date;

    @Column(name = "exam_time")
    private LocalTime time; // 선택

    @Column(length = 500)
    private String scope;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ExamWeight weight;

    @OneToMany(mappedBy = "exam", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<ScopeItem> scopeItems = new ArrayList<>();

    protected Exam() {
    }

    Exam(Subject subject) {
        this.subject = subject;
    }

    void update(LocalDate date, LocalTime time, String scope, ExamWeight weight) {
        this.date = date;
        this.time = time;
        this.scope = scope;
        this.weight = weight;
    }

    public LocalDate getDate() {
        return date;
    }

    public LocalTime getTime() {
        return time;
    }

    public String getScope() {
        return scope;
    }

    public ExamWeight getWeight() {
        return weight;
    }

    public Long getId() {
        return id;
    }

    public List<ScopeItem> getScopeItems() {
        return scopeItems;
    }
}
