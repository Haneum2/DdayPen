package com.ddaypen.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;

@Entity
@Table(name = "users")
public class User {

    public static final int MAX_FAILED_LOGINS = 5;
    public static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 20)
    private String loginId;

    @Column(nullable = false, unique = true, length = 254)
    private String email;

    @Column(nullable = false)
    private boolean emailVerified;

    /** BCrypt 해시({bcrypt} 접두사 포함). 원문은 어디에도 저장하지 않는다. */
    @Column(nullable = false, length = 100)
    private String passwordHash;

    /** 화면에 부르는 이름(1~12자). null이면 아이디를 쓴다. */
    @Column(length = 12)
    private String nickname;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LearnerType learnerType = LearnerType.UNIVERSITY;

    // 요일별 공부 가능 시간(분). null = 아직 설정 안 함 (F1에서 입력)
    private Integer studyMinutesMon;
    private Integer studyMinutesTue;
    private Integer studyMinutesWed;
    private Integer studyMinutesThu;
    private Integer studyMinutesFri;
    private Integer studyMinutesSat;
    private Integer studyMinutesSun;

    @Column(nullable = false)
    private int failedLoginCount;

    private Instant lockedUntil;

    @Column(nullable = false)
    private Instant createdAt;

    protected User() {
    }

    public User(String loginId, String email, String passwordHash) {
        this.loginId = loginId;
        this.email = email;
        this.passwordHash = passwordHash;
        this.createdAt = Instant.now();
    }

    public boolean isLocked(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /** 실패 횟수를 늘리고, 한도에 닿으면 잠근다. */
    public void recordFailedLogin(Instant now) {
        failedLoginCount++;
        if (failedLoginCount >= MAX_FAILED_LOGINS) {
            lockedUntil = now.plus(LOCK_DURATION);
            failedLoginCount = 0;
        }
    }

    public void resetLoginFailures() {
        failedLoginCount = 0;
        lockedUntil = null;
    }

    public void verifyEmail() {
        emailVerified = true;
    }

    public void updateProfile(LearnerType learnerType, ProfileController.StudyMinutes m) {
        this.learnerType = learnerType;
        studyMinutesMon = m.mon();
        studyMinutesTue = m.tue();
        studyMinutesWed = m.wed();
        studyMinutesThu = m.thu();
        studyMinutesFri = m.fri();
        studyMinutesSat = m.sat();
        studyMinutesSun = m.sun();
    }

    public ProfileController.StudyMinutes getStudyMinutes() {
        return new ProfileController.StudyMinutes(studyMinutesMon, studyMinutesTue, studyMinutesWed,
                studyMinutesThu, studyMinutesFri, studyMinutesSat, studyMinutesSun);
    }

    public void changeNickname(String nickname) {
        this.nickname = nickname;
    }

    /** 닉네임이 있으면 닉네임, 없으면 아이디 */
    public String getDisplayName() {
        return nickname != null ? nickname : loginId;
    }

    public void changePassword(String newPasswordHash) {
        passwordHash = newPasswordHash;
        resetLoginFailures();
    }

    public Long getId() {
        return id;
    }

    public String getLoginId() {
        return loginId;
    }

    public String getEmail() {
        return email;
    }

    public boolean isEmailVerified() {
        return emailVerified;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public LearnerType getLearnerType() {
        return learnerType;
    }

    public int getFailedLoginCount() {
        return failedLoginCount;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }
}
