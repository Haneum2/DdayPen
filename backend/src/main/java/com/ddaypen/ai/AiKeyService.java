package com.ddaypen.ai;

import com.ddaypen.common.ApiException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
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
     * ownKey가 있으면 서비스 한도(usage)는 적용되지 않는다. ownKeyProviders: 본인 키로 등록할 수 있는 공급자.
     * serviceProvider: 서비스 기본 AI 공급자(무료 티어 안내 문구용), serviceAvailable: 지금 부를 수 있는지
     */
    public record Status(OwnKey ownKey, List<AiProvider.Type> ownKeyProviders, AiProvider.Type serviceProvider,
            boolean serviceAvailable, boolean budgetExhausted, List<Usage> usage) {
    }

    static final List<AiProvider.Type> BYOK = Arrays.stream(AiProvider.Type.values()).filter(AiProvider.Type::byok).toList();
    private static final Map<AiProvider.Type, String> NAMES = Map.of(
            AiProvider.Type.ANTHROPIC, "Claude", AiProvider.Type.GEMINI, "Gemini", AiProvider.Type.OPENAI, "GPT");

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
        return new Status(own, BYOK, props.defaultAi().provider(), gateway.serviceAvailable(),
                gateway.budgetExhausted(), usage);
    }

    /** 짧은 확인 호출로 쓸 수 있는 키인지 본 뒤 암호화해 저장한다. 실패하면 저장하지 않는다. type이 없으면 Claude(예전 화면 호환) */
    @Transactional
    public Status register(Long userId, AiProvider.Type type, String rawKey) {
        AiProvider.Type chosen = type == null ? AiProvider.Type.ANTHROPIC : type;
        if (!chosen.byok()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "AI_KEY_PROVIDER", "본인 키로 쓸 수 없는 공급자예요.");
        }
        String key = rawKey == null ? "" : rawKey.trim();
        if (key.length() < 20 || key.length() > 300 || key.chars().anyMatch(Character::isWhitespace)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "AI_KEY_FORMAT", "API 키 형식이 올바르지 않아요. 복사한 키를 그대로 붙여 넣어 주세요.");
        }
        AiProvider.Type looksLike = guess(key);
        if (looksLike != null && looksLike != chosen) { // 확인 호출 전에 잘못 고른 공급자를 알려 준다
            throw new ApiException(HttpStatus.BAD_REQUEST, "AI_KEY_PROVIDER_MISMATCH",
                    "이 키는 " + NAMES.get(looksLike) + " 키처럼 보여요. 공급자를 " + NAMES.get(looksLike) + "(으)로 골라 주세요.");
        }
        AiProvider provider = providers.get(chosen);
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

    /** 키 앞부분으로 공급자를 짐작한다. 모르는 형식이면 null(확인 호출이 최종 판단) */
    static AiProvider.Type guess(String key) {
        if (key.startsWith("sk-ant-")) {
            return AiProvider.Type.ANTHROPIC;
        }
        if (key.startsWith("AIza")) {
            return AiProvider.Type.GEMINI;
        }
        if (key.startsWith("sk-")) {
            return AiProvider.Type.OPENAI;
        }
        return null;
    }

    @Transactional
    public Status delete(Long userId) {
        keys.deleteByUserId(userId);
        return status(userId);
    }
}
