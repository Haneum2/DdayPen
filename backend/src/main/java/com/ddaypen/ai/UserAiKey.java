package com.ddaypen.ai;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** 사용자 본인 AI 키(사용자당 1개). encryptedKey만 저장하고 화면에는 last4만 보인다 */
@Entity
@Table(name = "user_ai_keys")
public class UserAiKey {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, unique = true)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AiProvider.Type provider;

    @Column(name = "encrypted_key", nullable = false, length = 1000)
    private String encryptedKey;

    @Column(name = "key_version", nullable = false)
    private int keyVersion;

    @Column(nullable = false, length = 8)
    private String last4;

    @Column(nullable = false)
    private Instant createdAt;

    protected UserAiKey() {
    }

    UserAiKey(Long userId) {
        this.userId = userId;
    }

    void replace(AiProvider.Type provider, String encryptedKey, int keyVersion, String last4) {
        this.provider = provider;
        this.encryptedKey = encryptedKey;
        this.keyVersion = keyVersion;
        this.last4 = last4;
        this.createdAt = Instant.now();
    }

    public Long getUserId() {
        return userId;
    }

    public AiProvider.Type getProvider() {
        return provider;
    }

    String getEncryptedKey() {
        return encryptedKey;
    }

    public String getLast4() {
        return last4;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
