package com.ddaypen.ai;

import com.ddaypen.common.ApiException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 본인 AI 키 등록·삭제와 AI 연동 상태 */
@Service
public class AiKeyService {

    public record OwnKey(AiProvider.Type provider, String last4, Instant createdAt) {
    }

    public record Usage(AiFeature feature, long used, int limit) {
    }

    /**
     * ownKey가 있으면 서비스 한도(usage)는 적용되지 않는다.
     * serviceProvider: 서비스 기본 AI 공급자(무료 티어 안내 문구용), serviceAvailable: 지금 부를 수 있는지
     */
    public record Status(OwnKey ownKey, AiProvider.Type ownKeyProvider, AiProvider.Type serviceProvider,
            boolean serviceAvailable, boolean budgetExhausted, List<Usage> usage) {
    }

    private final AiProviders providers;
    private final AiProperties props;
    private final AiKeyCipher cipher;
    private final UserAiKeyRepository keys;
    private final AiGateway gateway;

    public AiKeyService(AiProviders providers, AiProperties props, AiKeyCipher cipher, UserAiKeyRepository keys,
            AiGateway gateway) {
        this.providers = providers;
        this.props = props;
        this.cipher = cipher;
        this.keys = keys;
        this.gateway = gateway;
    }

    @Transactional(readOnly = true)
    public Status status(Long userId) {
        OwnKey own = keys.findByUserId(userId)
                .map(k -> new OwnKey(k.getProvider(), k.getLast4(), k.getCreatedAt())).orElse(null);
        List<Usage> usage = Arrays.stream(AiFeature.values())
                .map(f -> new Usage(f, gateway.usedToday(userId, f), props.limitOf(f))).toList();
        return new Status(own, props.byok().provider(), props.defaultAi().provider(), gateway.serviceAvailable(),
                gateway.budgetExhausted(), usage);
    }

    /** 짧은 확인 호출로 쓸 수 있는 키인지 본 뒤 암호화해 저장한다. 실패하면 저장하지 않는다 */
    @Transactional
    public Status register(Long userId, String rawKey) {
        String key = rawKey == null ? "" : rawKey.trim();
        if (key.length() < 20 || key.length() > 300 || key.chars().anyMatch(Character::isWhitespace)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "AI_KEY_FORMAT", "API 키 형식이 올바르지 않아요. 복사한 키를 그대로 붙여 넣어 주세요.");
        }
        AiProvider provider = providers.get(props.byok().provider()); // 본인 키는 지금 Claude만
        try {
            provider.verify(key);
        } catch (AiProvider.ProviderException e) {
            switch (e.code()) {
                case "AUTH" -> throw new ApiException(HttpStatus.BAD_REQUEST, "AI_KEY_INVALID",
                        "API 키가 올바르지 않아요. 키를 다시 확인해 주세요.");
                case "FORBIDDEN" -> throw new ApiException(HttpStatus.BAD_REQUEST, "AI_KEY_FORBIDDEN",
                        "이 API 키로는 디데이펜이 쓰는 모델을 쓸 수 없어요. 키 권한이나 결제 상태를 확인해 주세요.");
                default -> throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_VERIFY_FAILED",
                        "키를 확인하지 못했어요. 잠시 후 다시 시도해 주세요.");
            }
        }
        UserAiKey entity = keys.findByUserId(userId).orElseGet(() -> new UserAiKey(userId));
        entity.replace(provider.type(), cipher.encrypt(key), AiKeyCipher.VERSION, key.substring(key.length() - 4));
        keys.save(entity);
        return status(userId);
    }

    @Transactional
    public Status delete(Long userId) {
        keys.deleteByUserId(userId);
        return status(userId);
    }
}
