package com.ddaypen.ai;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.context.properties.bind.Name;

/**
 * AI 연동 설정(ddaypen.ai.*). 수치는 모두 여기서 바꾸고 코드에 박지 않는다. 비밀 값은 환경 변수로만 받는다.
 *
 * @param keySecret 사용자 키 암호화용 AES-256 키, base64 32바이트(DDAYPEN_AI_KEY_SECRET)
 * @param defaultAi 서비스 기본 AI(무료 티어, ddaypen.ai.default.*)
 * @param byok 사용자 본인 키(ddaypen.ai.byok.*)
 * @param dailyLimit 서비스 기본 AI의 사용자별·기능별 하루 횟수(한국 시간). 비우면 DEFAULT_DAILY_LIMIT
 */
@ConfigurationProperties("ddaypen.ai")
public record AiProperties(
        @DefaultValue("") String keySecret,
        @Name("default") @DefaultValue DefaultAi defaultAi,
        @DefaultValue Byok byok,
        Map<AiFeature, Integer> dailyLimit) {

    /**
     * 서비스 기본 AI. enabled=false 또는 monthlyBudgetKrw=0이면 규칙 기반만 동작한다.
     *
     * @param apiKey DDAYPEN_AI_DEFAULT_API_KEY. 비어 있으면 끈 것과 같다
     * @param cooldownSeconds 공급자가 429(요청 한도 초과·쿼터 소진)를 주면 이 시간 동안 다시 부르지 않는다
     * @param serviceDailyLimit 서비스 전체 하루 호출 상한(모든 사용자 합, 한국 시간)
     * @param serviceMonthlyLimit 서비스 전체 월 호출 상한
     * @param monthlyBudgetKrw 추정 비용 월 상한(원). 0이면 끈다. 무료 티어는 단가가 0이라 비용은 쌓이지 않는다
     */
    public record DefaultAi(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("GEMINI") AiProvider.Type provider,
            @DefaultValue("") String apiKey,
            @DefaultValue("gemini-3.5-flash-lite") String model,
            @DefaultValue("30") int timeoutSeconds,
            @DefaultValue("1") int maxRetries,
            @DefaultValue("600") long cooldownSeconds,
            @DefaultValue("1000") int serviceDailyLimit,
            @DefaultValue("20000") int serviceMonthlyLimit,
            @DefaultValue("10000") BigDecimal monthlyBudgetKrw,
            @DefaultValue("0") BigDecimal inputUsdPerMtok,
            @DefaultValue("0") BigDecimal outputUsdPerMtok,
            @DefaultValue("1400") BigDecimal usdKrw) {

        /** 켜져 있고, 키가 있고, 예산이 0이 아닐 때만 쓸 수 있다 */
        boolean configured() {
            return enabled && !apiKey.isBlank() && monthlyBudgetKrw.signum() > 0;
        }

        @Override
        public String toString() {
            return "DefaultAi[enabled=" + enabled + ", provider=" + provider + ", model=" + model + ", apiKey=***]";
        }
    }

    /** 사용자 본인 키(지금은 Claude만). 서비스 한도·예산과 무관하다 */
    public record Byok(
            @DefaultValue("ANTHROPIC") AiProvider.Type provider,
            @DefaultValue("claude-haiku-5-5") String model,
            @DefaultValue("60") int timeoutSeconds,
            @DefaultValue("2") int maxRetries) {
    }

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

    @Override
    public String toString() {
        return "AiProperties[keySecret=***, defaultAi=" + defaultAi + ", byok=" + byok + "]";
    }
}
