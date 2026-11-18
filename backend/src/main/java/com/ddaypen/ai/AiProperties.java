package com.ddaypen.ai;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * AI 연동 설정(ddaypen.ai.*). 비밀 값(serviceApiKey, keySecret)은 환경 변수로만 받는다.
 *
 * @param serviceApiKey 서비스 기본 AI 키(DDAYPEN_AI_API_KEY). 비어 있으면 무료 AI를 쓸 수 없다
 * @param keySecret 사용자 키 암호화용 AES-256 키, base64 32바이트(DDAYPEN_AI_KEY_SECRET)
 * @param dailyLimit 기능별 하루 무료 횟수(한국 시간 기준, 본인 키 사용자는 적용 안 함). 비우면 DEFAULT_DAILY_LIMIT
 * @param monthlyBudgetKrw 서비스 키 호출의 이번 달 누적 추정 비용 상한(원)
 * @param inputUsdPerMtok 입력 100만 토큰당 가격(USD, 공급자 가격표 기준)
 * @param usdKrw 비용 추정용 환율
 */
@ConfigurationProperties("ddaypen.ai")
public record AiProperties(
        @DefaultValue("") String serviceApiKey,
        @DefaultValue("") String keySecret,
        @DefaultValue("claude-haiku-5-5") String model,
        Map<AiFeature, Integer> dailyLimit,
        @DefaultValue("30000") BigDecimal monthlyBudgetKrw,
        @DefaultValue("0.10") BigDecimal inputUsdPerMtok,
        @DefaultValue("0.50") BigDecimal outputUsdPerMtok,
        @DefaultValue("1400") BigDecimal usdKrw) {

    /** 하루 한도 기본값(느슨하게). 설정에서 기능별로 덮어쓴다 */
    static final Map<AiFeature, Integer> DEFAULT_DAILY_LIMIT = Map.of(AiFeature.MEMO_ANALYSIS, 20, AiFeature.TASK_PHRASING, 10);

    public AiProperties {
        Map<AiFeature, Integer> merged = new EnumMap<>(DEFAULT_DAILY_LIMIT);
        if (dailyLimit != null) {
            merged.putAll(dailyLimit);
        }
        dailyLimit = Map.copyOf(merged);
    }

    int limitOf(AiFeature feature) {
        return dailyLimit.getOrDefault(feature, 0);
    }
}
