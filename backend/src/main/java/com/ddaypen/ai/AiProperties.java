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
 * @param defaultAi 서비스 기본 AI(ddaypen.ai.default.*): 켜기·공급자 고르기·한도·예산
 * @param providers 공급자별 연결 값(ddaypen.ai.providers.*): 모델·주소·타임아웃·재시도, 서비스 기본 AI로 쓸 때의 키
 * @param dailyLimit 서비스 기본 AI의 사용자별·기능별 하루 횟수(한국 시간). 비우면 DEFAULT_DAILY_LIMIT
 */
@ConfigurationProperties("ddaypen.ai")
public record AiProperties(
        @DefaultValue("") String keySecret,
        @Name("default") @DefaultValue DefaultAi defaultAi,
        @DefaultValue Providers providers,
        Map<AiFeature, Integer> dailyLimit) {

    /**
     * 서비스 기본 AI. enabled=false, 고른 공급자의 키가 없음, monthlyBudgetKrw=0 중 하나면 규칙 기반만 동작한다.
     * 기본 프로필(공개 배포)은 꺼 두고 demo 프로필에서만 켠다.
     *
     * @param provider GEMINI(무료 티어) 또는 GATEWAY(학교 API Gateway, 개발·시연용)
     * @param cooldownSeconds 공급자가 429·402(한도·크레딧 소진)나 401(키 비활성)을 주면 이 시간 동안 다시 부르지 않는다
     * @param serviceDailyLimit 서비스 전체 하루 호출 상한(모든 사용자 합, 한국 시간)
     * @param serviceMonthlyLimit 서비스 전체 월 호출 상한
     * @param monthlyBudgetKrw 비용 월 상한(원). 0이면 끈다. 공급자가 실제 비용을 주면(게이트웨이) 그 값, 아니면 추정 값으로 센다
     * @param inputUsdPerMtok 실제 비용을 안 주는 공급자의 추정 단가(USD/100만 토큰). 무료 티어는 0
     */
    public record DefaultAi(
            @DefaultValue("false") boolean enabled,
            @DefaultValue("GEMINI") AiProvider.Type provider,
            @DefaultValue("600") long cooldownSeconds,
            @DefaultValue("1000") int serviceDailyLimit,
            @DefaultValue("20000") int serviceMonthlyLimit,
            @DefaultValue("10000") BigDecimal monthlyBudgetKrw,
            @DefaultValue("0") BigDecimal inputUsdPerMtok,
            @DefaultValue("0") BigDecimal outputUsdPerMtok,
            @DefaultValue("1400") BigDecimal usdKrw) {
    }

    /** 공급자별 연결 값. 본인 키 호출도 같은 모델·타임아웃을 쓴다 */
    public record Providers(
            @DefaultValue Conn anthropic,
            @DefaultValue Conn gemini,
            @DefaultValue Conn openai,
            @DefaultValue Conn gateway) {

        public Conn of(AiProvider.Type type) {
            return switch (type) {
                case ANTHROPIC -> anthropic;
                case GEMINI -> gemini;
                case OPENAI -> openai;
                case GATEWAY -> gateway;
            };
        }
    }

    /**
     * @param apiKey 서비스 기본 AI로 쓸 때의 키(환경 변수). 본인 키 전용 공급자는 비워 둔다
     * @param baseUrl OpenAI 호환 공급자(OPENAI·GATEWAY)의 주소. SDK를 쓰는 공급자는 무시
     * @param reasoningEffort OpenAI 호환 공급자에 보낼 reasoning_effort. 비우면 보내지 않는다
     */
    public record Conn(
            @DefaultValue("") String model,
            @DefaultValue("") String apiKey,
            @DefaultValue("") String baseUrl,
            @DefaultValue("") String reasoningEffort,
            @DefaultValue("30") int timeoutSeconds,
            @DefaultValue("1") int maxRetries) {

        @Override
        public String toString() {
            return "Conn[model=" + model + ", baseUrl=" + baseUrl + ", apiKey=***]";
        }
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

    /** 서비스 기본 AI로 고른 공급자의 키 */
    String serviceApiKey() {
        return providers.of(defaultAi.provider()).apiKey();
    }

    /** 켜져 있고, 고른 공급자의 키와 모델이 있고, 예산이 0이 아닐 때만 서비스 기본 AI를 쓸 수 있다 */
    boolean serviceConfigured() {
        Conn conn = providers.of(defaultAi.provider());
        return defaultAi.enabled() && !conn.apiKey().isBlank() && !conn.model().isBlank()
                && defaultAi.monthlyBudgetKrw().signum() > 0;
    }

    @Override
    public String toString() {
        return "AiProperties[keySecret=***, defaultAi=" + defaultAi + ", providers=" + providers + "]";
    }
}
