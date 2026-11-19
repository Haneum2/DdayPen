package com.ddaypen.ai;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** AI 테스트 공용: 실제 공급자 대신 모의 공급자(Gemini·Claude 각각), 시간을 옮길 수 있는 시계 */
@TestConfiguration
public class AiTestSupport {

    /** 받은 키·요청을 기록하고, 응답·토큰 수·실패를 조절할 수 있는 모의 공급자. 네트워크를 쓰지 않는다 */
    public static class MockAiProvider implements AiProvider {

        private final Type type;
        public final List<String> keysUsed = new ArrayList<>();
        public final List<Request> requests = new ArrayList<>();
        public List<String> responses = new ArrayList<>(); // 차례로 돌려줄 응답, 비면 "모의 응답"
        public long inputTokens = 100;
        public long outputTokens = 50;
        public String failCode; // null이 아니면 complete가 실패(RATE_LIMIT = 공급자 429, CREDIT = 402, AUTH = 401)
        public AiProvider.Billing billing; // 응답에 붙일 실제 비용(게이트웨이 흉내), null이면 없음
        public Runnable beforeReply; // 응답 직전에 실행(동시 호출 테스트에서 응답을 붙잡아 둘 때), null이면 없음
        public String verifyFailCode; // null이 아니면 verify가 실패
        public int readOnlyTxCalls; // 읽기 전용 트랜잭션 안에서 불린 횟수(PostgreSQL은 그 안에서 사용 기록 INSERT를 거부, H2는 통과)

        public MockAiProvider(Type type) {
            this.type = type;
        }

        public void reset() {
            keysUsed.clear();
            requests.clear();
            responses = new ArrayList<>();
            inputTokens = 100;
            outputTokens = 50;
            failCode = null;
            billing = null;
            beforeReply = null;
            verifyFailCode = null;
            readOnlyTxCalls = 0;
        }

        @Override
        public Type type() {
            return type;
        }

        @Override
        public String model() {
            return "mock-" + type.name().toLowerCase();
        }

        @Override
        public Result complete(String apiKey, Request request) {
            keysUsed.add(apiKey);
            requests.add(request);
            if (org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
                readOnlyTxCalls++;
            }
            if (beforeReply != null) {
                beforeReply.run();
            }
            if (failCode != null) {
                throw new ProviderException(failCode, "모의 실패");
            }
            String text = responses.isEmpty() ? "모의 응답" : responses.remove(0);
            return new Result(text, inputTokens, outputTokens, billing);
        }

        @Override
        public void verify(String apiKey) {
            if (verifyFailCode != null) {
                throw new ProviderException(verifyFailCode, "모의 확인 실패");
            }
        }
    }

    /** 테스트에서 하루·한 달을 넘길 수 있는 시계 */
    public static class MutableClock extends Clock {

        public Instant now = Instant.parse("2026-11-18T03:00:00Z"); // 한국 시간 11/18 12:00

        public void plus(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            MutableClock self = this;
            return new Clock() {
                @Override
                public ZoneId getZone() {
                    return zone;
                }

                @Override
                public Clock withZone(ZoneId z) {
                    return self.withZone(z);
                }

                @Override
                public Instant instant() {
                    return self.now;
                }
            };
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    /** 서비스 기본 AI(무료 티어) 자리 */
    @Bean
    MockAiProvider gemini() {
        return new MockAiProvider(AiProvider.Type.GEMINI);
    }

    /** 사용자 본인 키 자리 */
    @Bean
    MockAiProvider claude() {
        return new MockAiProvider(AiProvider.Type.ANTHROPIC);
    }

    /** 본인 키 GPT 자리 */
    @Bean
    MockAiProvider gpt() {
        return new MockAiProvider(AiProvider.Type.OPENAI);
    }

    /** 학교 API Gateway(서비스 기본 AI를 GATEWAY로 고를 때) 자리 */
    @Bean
    MockAiProvider gatewayAi() {
        return new MockAiProvider(AiProvider.Type.GATEWAY);
    }

    @Bean
    @Primary
    AiProviders mockProviders(MockAiProvider gemini, MockAiProvider claude, MockAiProvider gpt, MockAiProvider gatewayAi) {
        return new AiProviders(List.of(gemini, claude, gpt, gatewayAi));
    }

    @Bean
    @Primary
    MutableClock mutableClock() {
        return new MutableClock();
    }
}
