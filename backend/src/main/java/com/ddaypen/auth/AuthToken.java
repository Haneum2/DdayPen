package com.ddaypen.auth;

import com.ddaypen.user.User;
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
import java.time.Duration;
import java.time.Instant;

/** 한 번만 쓸 수 있고 만료 시각이 있는 토큰. 원문이 아닌 SHA-256 해시만 저장한다. */
@Entity
@Table(name = "auth_tokens")
public class AuthToken {

    public enum Type {
        EMAIL_VERIFY(Duration.ofHours(24)),
        PASSWORD_RESET(Duration.ofMinutes(30));

        final Duration validity;

        Type(Duration validity) {
            this.validity = validity;
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Type type;

    @Column(nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Column(nullable = false)
    private Instant expiresAt;

    private Instant usedAt;

    @Column(nullable = false)
    private Instant createdAt;

    protected AuthToken() {
    }

    AuthToken(User user, Type type, String tokenHash, Instant now) {
        this.user = user;
        this.type = type;
        this.tokenHash = tokenHash;
        this.createdAt = now;
        this.expiresAt = now.plus(type.validity);
    }

    boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    boolean isUsed() {
        return usedAt != null;
    }

    void markUsed(Instant now) {
        usedAt = now;
    }

    User getUser() {
        return user;
    }

    Instant getCreatedAt() {
        return createdAt;
    }
}
