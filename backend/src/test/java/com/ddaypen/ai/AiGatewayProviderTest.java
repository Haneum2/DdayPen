package com.ddaypen.ai;

import static com.ddaypen.ai.AiApiTest.catchApi;
import static org.assertj.core.api.Assertions.assertThat;

import com.ddaypen.ai.AiTestSupport.MockAiProvider;
import com.ddaypen.ai.AiTestSupport.MutableClock;
import com.ddaypen.common.ApiException;
import com.ddaypen.user.User;
import com.ddaypen.user.UserRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * 서비스 기본 AI를 학교 API Gateway로 고른 경우(ddaypen.ai.default.provider=GATEWAY). 공급자는 모의 구현.
 * 401(키 비활성) → 닫고 규칙 기반, 402(크레딧)·429 → 한도 소진 선택지, billing의 실제 비용을 기록하고 월 예산에 센다.
 */
@SpringBootTest(properties = {
        "ddaypen.ai.default.provider=GATEWAY",
        "ddaypen.ai.default.monthly-budget-krw=10",
        "ddaypen.ai.default.cooldown-seconds=600"})
@ActiveProfiles("test")
@Import(AiTestSupport.class)
@ExtendWith(OutputCaptureExtension.class)
class AiGatewayProviderTest {

    static final AiProvider.Request REQ = new AiProvider.Request("지시문", "연락처 010-1234-5678 메모", 1000);
    static final List<String> LIMIT = List.of("RETRY_TOMORROW", "ASK_MY_AI", "CONTINUE_WITHOUT_AI");
    static final List<String> OFF = List.of("ASK_MY_AI", "CONTINUE_WITHOUT_AI");

    @Autowired
    AiGateway gateway;

    @Autowired
    MockAiProvider gatewayAi;

    @Autowired
    MockAiProvider gemini;

    @Autowired
    MutableClock clock;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    Long alice;

    @BeforeEach
    void setUp() {
        jdbc.update("delete from users");
        gatewayAi.reset();
        gemini.reset();
        clock.now = Instant.parse("2026-11-19T03:00:00Z");
        gateway.reopenService();
        alice = users.save(new User("alice", "alice@example.com", "{noop}x")).getId();
    }

    @Test
    void 게이트웨이를_고르면_게이트웨이_키로_부르고_개인정보를_가린다() {
        gateway.call(alice, AiFeature.MEMO_ANALYSIS, REQ);

        assertThat(gatewayAi.keysUsed).containsExactly("test-gateway-key");
        assertThat(gemini.keysUsed).isEmpty();
        assertThat(gatewayAi.requests.get(0).user()).doesNotContain("010-1234-5678");
        assertThat(jdbc.queryForObject("select provider || ':' || model from ai_usage_logs", String.class))
                .isEqualTo("GATEWAY:mock-gateway");
    }

    @Test
    void billing이_있으면_실제_비용과_차감_크레딧을_기록하고_없으면_추정_값을_쓴다() {
        gatewayAi.billing = new AiProvider.Billing(new BigDecimal("0.00012"), new BigDecimal("0.174"), new BigDecimal("0.174"));
        gateway.call(alice, AiFeature.MEMO_ANALYSIS, REQ);
        gatewayAi.billing = null;
        gateway.call(alice, AiFeature.TASK_PHRASING, REQ);

        List<Map<String, Object>> rows = jdbc.queryForList(
                "select cost_krw, cost_usd, deducted_credit from ai_usage_logs order by id");
        assertThat((BigDecimal) rows.get(0).get("cost_krw")).isEqualByComparingTo("0.174");
        assertThat((BigDecimal) rows.get(0).get("cost_usd")).isEqualByComparingTo("0.00012");
        assertThat((BigDecimal) rows.get(0).get("deducted_credit")).isEqualByComparingTo("0.174");
        assertThat((BigDecimal) rows.get(1).get("cost_krw")).isEqualByComparingTo("0"); // 추정 단가 0
        assertThat(rows.get(1).get("cost_usd")).isNull();
        assertThat(rows.get(1).get("deducted_credit")).isNull();
    }

    @Test
    void 실제_비용_합계가_월_예산에_닿으면_한도_소진_선택지로_막는다() {
        gatewayAi.billing = new AiProvider.Billing(null, new BigDecimal("6"), new BigDecimal("6"));
        gateway.call(alice, AiFeature.MEMO_ANALYSIS, REQ);
        gateway.call(alice, AiFeature.MEMO_ANALYSIS, REQ); // 12원 ≥ 10원

        ApiException e = catchApi(() -> gateway.call(alice, AiFeature.MEMO_ANALYSIS, REQ));
        assertThat(e.getCode()).isEqualTo("AI_BUDGET_EXHAUSTED");
        assertThat(e.getExtra().get("options")).isEqualTo(LIMIT);
        assertThat(gatewayAi.keysUsed).hasSize(2);
    }

    @Test
    void 키가_비활성이면_서비스_AI를_닫고_규칙_기반으로_보낸다(CapturedOutput output) {
        gatewayAi.failCode = "AUTH";
        ApiException e = catchApi(() -> gateway.call(alice, AiFeature.MEMO_ANALYSIS, REQ));
        assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(e.getCode()).isEqualTo("AI_UNAVAILABLE");
        assertThat(e.getExtra().get("options")).isEqualTo(OFF);

        gatewayAi.failCode = null; // 닫혀 있는 동안은 부르지 않는다
        assertThat(catchApi(() -> gateway.call(alice, AiFeature.MEMO_ANALYSIS, REQ)).getCode()).isEqualTo("AI_PROVIDER_LIMIT");
        assertThat(gatewayAi.keysUsed).hasSize(1);
        assertThat(gateway.serviceAvailable()).isFalse();
        assertThat(output.getAll()).contains("service AI key rejected").doesNotContain("test-gateway-key");

        clock.plus(Duration.ofSeconds(601)); // 콘솔에서 키를 다시 켰다면 쉬는 시간 뒤 다시 된다
        gateway.call(alice, AiFeature.MEMO_ANALYSIS, REQ);
        assertThat(gatewayAi.keysUsed).hasSize(2);
    }

    @Test
    void 크레딧_소진_402는_한도_소진_선택지로_바꾸고_잠시_닫는다() {
        gatewayAi.failCode = "CREDIT";
        ApiException e = catchApi(() -> gateway.call(alice, AiFeature.MEMO_ANALYSIS, REQ));
        assertThat(e.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(e.getCode()).isEqualTo("AI_BUDGET_EXHAUSTED");
        assertThat(e.getExtra().get("options")).isEqualTo(LIMIT);

        gatewayAi.failCode = null;
        catchApi(() -> gateway.call(alice, AiFeature.TASK_PHRASING, REQ));
        assertThat(gatewayAi.keysUsed).hasSize(1);
        assertThat(jdbc.queryForObject("select error_code from ai_usage_logs", String.class)).isEqualTo("CREDIT");
    }

    @Test
    void 속도_제한_429는_기존_한도_소진_선택지로_바꾼다() {
        gatewayAi.failCode = "RATE_LIMIT";
        ApiException e = catchApi(() -> gateway.call(alice, AiFeature.MEMO_ANALYSIS, REQ));
        assertThat(e.getCode()).isEqualTo("AI_PROVIDER_LIMIT");
        assertThat(e.getExtra().get("options")).isEqualTo(LIMIT);
    }
}
