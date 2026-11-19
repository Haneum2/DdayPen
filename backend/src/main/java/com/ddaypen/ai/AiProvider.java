package com.ddaypen.ai;

/**
 * AI 공급자 공통 인터페이스. 서비스 기본 AI(Gemini 무료 티어 또는 학교 API Gateway)와
 * 사용자 본인 키(Claude·Gemini·GPT)가 각각 구현체를 쓴다.
 * 구현체는 apiKey와 입력 원문을 로그·예외 메시지에 남기지 않는다.
 */
public interface AiProvider {

    enum Type {
        ANTHROPIC,
        GEMINI,
        OPENAI,
        /** 학교(국립목포대학교) API Gateway, OpenAI 호환. 개발·시연용 서비스 기본 AI로만 쓴다 */
        GATEWAY;

        /** 사용자가 본인 키로 등록할 수 있는 공급자 */
        public boolean byok() {
            return this != GATEWAY;
        }
    }

    /** system: 지시문, user: 입력. maxTokens: 출력 상한. json: JSON만 받기(지원하는 공급자는 응답 형식을 강제) */
    record Request(String system, String user, long maxTokens, boolean json) {

        public Request(String system, String user, long maxTokens) {
            this(system, user, maxTokens, false);
        }

        Request withUser(String newUser) {
            return new Request(system, newUser, maxTokens, json);
        }

        @Override
        public String toString() {
            return "Request[***]"; // 원문이 로그에 찍히지 않게
        }
    }

    /** 토큰 수는 공급자가 알려 주지 않으면 null. billing: 공급자가 알려 준 실제 비용(게이트웨이), 없으면 null */
    record Result(String text, Long inputTokens, Long outputTokens, Billing billing) {

        public Result(String text, Long inputTokens, Long outputTokens) {
            this(text, inputTokens, outputTokens, null);
        }

        @Override
        public String toString() {
            return "Result[inputTokens=" + inputTokens + ", outputTokens=" + outputTokens + ", billing=" + billing + "]";
        }
    }

    /** 호출 한 번의 실제 비용. 값마다 공급자가 안 주면 null */
    record Billing(java.math.BigDecimal costUsd, java.math.BigDecimal costKrw, java.math.BigDecimal deductedCredit) {
    }

    /**
     * 공급자 호출 실패. code는 기록용이고 키·원문을 담지 않는다.
     * AUTH(401: 키 무효·비활성), FORBIDDEN, RATE_LIMIT(429: 분당 한도·일일 쿼터 소진), CREDIT(402: 크레딧 소진·부족),
     * SERVER, NETWORK, OTHER
     */
    class ProviderException extends RuntimeException {

        private final String code;

        public ProviderException(String code, String message) {
            super(message);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }

    Type type();

    /** 기록용 모델 이름 */
    String model();

    Result complete(String apiKey, Request request);

    /** 등록할 키가 쓸 수 있는지 짧게 확인한다. 쓸 수 없으면 ProviderException(AUTH 등) */
    void verify(String apiKey);
}
