package com.ddaypen.subject;

import com.ddaypen.user.User;
import jakarta.persistence.CascadeType;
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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "subjects")
public class Subject {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(nullable = false, length = 30)
    private String name;

    /** 디자인 토큰 --subject-1 ~ --subject-6 */
    @Column(nullable = false)
    private int color;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ExamFormat examFormat;

    @Column(nullable = false)
    private int difficulty; // 1~5

    @Column(name = "study_amount", nullable = false)
    private int studyAmount; // 1~5 지금까지 공부한 정도

    @Column(nullable = false)
    private Instant createdAt;

    @OneToOne(mappedBy = "subject", cascade = CascadeType.ALL, orphanRemoval = true)
    private Exam exam; // 없을 수 있음

    protected Subject() {
    }

    Subject(User user) {
        this.user = user;
        this.createdAt = Instant.now();
    }

    void update(String name, int color, ExamFormat examFormat, int difficulty, int studyAmount) {
        this.name = name;
        this.color = color;
        this.examFormat = examFormat;
        this.difficulty = difficulty;
        this.studyAmount = studyAmount;
    }

    /** 시험이 없으면 만들어서 돌려준다. */
    Exam examForUpdate() {
        if (exam == null) {
            exam = new Exam(this);
        }
        return exam;
    }

    void removeExam() {
        exam = null;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public int getColor() {
        return color;
    }

    public ExamFormat getExamFormat() {
        return examFormat;
    }

    public int getDifficulty() {
        return difficulty;
    }

    public int getStudyAmount() {
        return studyAmount;
    }

    public Exam getExam() {
        return exam;
    }
}
