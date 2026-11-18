package com.ddaypen.ai;

/**
 * AI 공급자 공통 인터페이스. 서비스 기본 AI와 사용자 본인 키는 같은 구현체를 쓰고 apiKey만 다르다.
 * 구현체는 apiKey를 로그·예외 메시지에 남기지 않는다.
 */
public interface AiProvider {

    enum Type {
        ANTHROPIC
    }

    /** system: 지시문, user: 입력. maxTokens: 출력 상한 */
    record Request(String system, String user, long maxTokens) {
    }

    /** 토큰 수는 공급자가 알려 주지 않으면 null */
    record Result(String text, Long inputTokens, Long outputTokens) {
    }

    /** 공급자 호출이 실패했을 때. code는 기록용(AUTH, RATE_LIMIT, SERVER, NETWORK, OTHER), 키·원문을 담지 않는다 */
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
