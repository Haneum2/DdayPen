package com.ddaypen.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ddaypen.ai.AiTestSupport.MockAiProvider;
import com.ddaypen.ai.AiTestSupport.MutableClock;
import com.ddaypen.auth.AuthController.AuthUser;
import com.ddaypen.common.ApiException;
import com.ddaypen.user.User;
import com.ddaypen.user.UserRepository;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** AI 연동: 키 할당·하루 한도·월 예산·키 암호화 저장·권한·기록. 공급자는 모의 구현 */
@SpringBootTest(properties = {
        "ddaypen.ai.daily-limit.memo-analysis=2",
        "ddaypen.ai.daily-limit.task-phrasing=1",
        "ddaypen.ai.monthly-budget-krw=100"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(AiTestSupport.class)
@ExtendWith(OutputCaptureExtension.class)
class AiApiTest {

    static final String ALICE_KEY = "sk-ant-api03-alice-secret-0000000000-a1b2";
    static final String SECRET_MEMO = "교수님이 3장 서술형 낸다고 하심 - 비밀 메모";
    static final AiProvider.Request REQ = new AiProvider.Request("지시문", SECRET_MEMO, 1000);

    @Autowired
    MockMvc mvc;

    @Autowired
    AiGateway gateway;

    @Autowired
    MockAiProvider provider;

    @Autowired
    MutableClock clock;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    AuthUser alice;
    AuthUser bob;

    @BeforeEach
    void setUp() {
        jdbc.update("delete from users"); // 키·기록은 cascade로 함께 지워진다
        provider.reset();
        clock.now = java.time.Instant.parse("2026-11-18T03:00:00Z");
        alice = save("alice");
        bob = save("bob");
    }

    // ---------- 키 할당 ----------

    @Test
    void 본인_키가_없으면_서비스_키로_있으면_본인_키로_부른다() throws Exception {
        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);
        register(alice, ALICE_KEY).andExpect(status().isOk());
        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);

        assertThat(provider.keysUsed).containsExactly("test-service-key", ALICE_KEY);
        assertThat(jdbc.queryForList("select key_source from ai_usage_logs order by id", String.class))
                .containsExactly("SERVICE", "USER");
    }

    // ---------- 하루 한도 ----------

    @Test
    void 하루_한도를_넘으면_선택지_세_개와_함께_막고_다음_날_다시_쓸_수_있다() {
        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);
        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);

        ApiException e = catchApi(() -> gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ));
        assertThat(e.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(e.getCode()).isEqualTo("AI_DAILY_LIMIT");
        assertThat(e.getExtra()).isEqualTo(Map.of("options", List.of("RETRY_TOMORROW", "CONTINUE_WITHOUT_AI", "CONNECT_OWN_KEY")));
        assertThat(provider.keysUsed).hasSize(2); // 막힌 호출은 공급자까지 가지 않는다

        // 기능별로 따로 센다, 다른 사용자도 따로 센다
        gateway.call(alice.id(), AiFeature.TASK_PHRASING, REQ);
        gateway.call(bob.id(), AiFeature.MEMO_ANALYSIS, REQ);

        // 한국 시간 다음 날 0시가 지나면 다시 쓸 수 있다
        clock.plus(Duration.ofHours(12)); // 11/19 00:00 KST
        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);
    }

    @Test
    void 실패한_호출은_한도에_세지_않고_기록에는_남는다() {
        provider.failCode = "SERVER";
        ApiException e = catchApi(() -> gateway.call(alice.id(), AiFeature.TASK_PHRASING, REQ));
        assertThat(e.getCode()).isEqualTo("AI_FAILED");

        provider.failCode = null;
        gateway.call(alice.id(), AiFeature.TASK_PHRASING, REQ); // 한도 1회가 아직 남아 있다
        assertThat(jdbc.queryForList("select success from ai_usage_logs order by id", Boolean.class))
                .containsExactly(false, true);
        assertThat(jdbc.queryForObject("select error_code from ai_usage_logs where success = false", String.class))
                .isEqualTo("SERVER");
    }

    @Test
    void 본인_키_사용자는_서비스_한도를_적용받지_않는다() throws Exception {
        register(alice, ALICE_KEY).andExpect(status().isOk());
        for (int i = 0; i < 5; i++) {
            gateway.call(alice.id(), AiFeature.TASK_PHRASING, REQ);
        }
        assertThat(provider.keysUsed).hasSize(5).containsOnly(ALICE_KEY);
    }

    // ---------- 월 예산 ----------

    @Test
    void 월_예산에_닿으면_무료_호출만_멈추고_본인_키와_다음_달은_된다() throws Exception {
        provider.inputTokens = 100_000_000; // 1억 토큰 × $0.10/100만 × 1400원 = 14,000원 > 예산 100원
        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);
        provider.inputTokens = 100;

        ApiException e = catchApi(() -> gateway.call(bob.id(), AiFeature.MEMO_ANALYSIS, REQ));
        assertThat(e.getCode()).isEqualTo("AI_BUDGET_EXHAUSTED");
        assertThat(e.getExtra()).containsKey("options");

        register(bob, "sk-ant-api03-bob-own-key-000000000000-z9y8").andExpect(status().isOk());
        gateway.call(bob.id(), AiFeature.MEMO_ANALYSIS, REQ); // 본인 키는 예산과 무관

        mvcAs(alice, get("/api/ai/status")).andExpect(jsonPath("$.budgetExhausted").value(true));

        clock.plus(Duration.ofDays(15)); // 12월
        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);
    }

    // ---------- 본인 키 등록·암호화 ----------

    @Test
    void 키는_암호화해_저장하고_응답에는_끝_4자리만_보인다(CapturedOutput output) throws Exception {
        String body = register(alice, ALICE_KEY)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownKey.provider").value("ANTHROPIC"))
                .andExpect(jsonPath("$.ownKey.last4").value("a1b2"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain(ALICE_KEY);

        String stored = jdbc.queryForObject("select encrypted_key from user_ai_keys", String.class);
        assertThat(stored).doesNotContain(ALICE_KEY).doesNotContain("alice-secret");

        mvcAs(alice, get("/api/ai/status")).andExpect(jsonPath("$.ownKey.last4").value("a1b2"))
                .andExpect(content -> assertThat(content.getResponse().getContentAsString()).doesNotContain(ALICE_KEY));
        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);
        assertThat(provider.keysUsed).containsExactly(ALICE_KEY); // 복호화한 키로 불렀다

        assertThat(output.getAll()).doesNotContain(ALICE_KEY).doesNotContain("test-service-key");
    }

    @Test
    void 확인_호출이_실패하면_저장하지_않고_이유를_알린다() throws Exception {
        provider.verifyFailCode = "AUTH";
        register(alice, ALICE_KEY).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AI_KEY_INVALID"));
        provider.verifyFailCode = "FORBIDDEN";
        register(alice, ALICE_KEY).andExpect(jsonPath("$.code").value("AI_KEY_FORBIDDEN"));
        provider.verifyFailCode = "NETWORK";
        register(alice, ALICE_KEY).andExpect(status().isServiceUnavailable());
        provider.verifyFailCode = null;
        register(alice, "짧은키").andExpect(jsonPath("$.code").value("AI_KEY_FORMAT"));
        register(alice, "sk-ant-api03 has spaces 0000000000").andExpect(jsonPath("$.code").value("AI_KEY_FORMAT"));

        assertThat(jdbc.queryForObject("select count(*) from user_ai_keys", Integer.class)).isZero();
    }

    @Test
    void 등록한_키가_나중에_거절되면_다시_등록하라고_알린다() throws Exception {
        register(alice, ALICE_KEY).andExpect(status().isOk());
        provider.failCode = "AUTH";
        assertThat(catchApi(() -> gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ)).getCode())
                .isEqualTo("AI_KEY_REJECTED");
    }

    // ---------- 권한 ----------

    @Test
    void 키와_상태는_본인_것만_보이고_지울_수_있다() throws Exception {
        register(alice, ALICE_KEY).andExpect(status().isOk());

        mvcAs(bob, get("/api/ai/status")).andExpect(jsonPath("$.ownKey").doesNotExist());
        mvcAs(bob, delete("/api/ai/key")).andExpect(status().isOk());
        mvcAs(alice, get("/api/ai/status")).andExpect(jsonPath("$.ownKey.last4").value("a1b2"));

        mvcAs(alice, delete("/api/ai/key")).andExpect(jsonPath("$.ownKey").doesNotExist());
        assertThat(jdbc.queryForObject("select count(*) from user_ai_keys", Integer.class)).isZero();
    }

    @Test
    void 로그인하지_않으면_401() throws Exception {
        mvc.perform(get("/api/ai/status")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/ai/key").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"apiKey\":\"" + ALICE_KEY + "\"}")).andExpect(status().isUnauthorized());
    }

    @Test
    void 상태에_오늘_사용량과_한도가_나온다() throws Exception {
        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);
        mvcAs(alice, get("/api/ai/status"))
                .andExpect(jsonPath("$.serviceAvailable").value(true))
                .andExpect(jsonPath("$.usage[0].feature").value("MEMO_ANALYSIS"))
                .andExpect(jsonPath("$.usage[0].used").value(1))
                .andExpect(jsonPath("$.usage[0].limit").value(2));
    }

    // ---------- 기록 ----------

    @Test
    void 호출마다_기능_토큰_소요시간을_남기고_원문은_어디에도_남기지_않는다(CapturedOutput output) {
        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);

        Map<String, Object> row = jdbc.queryForMap("select * from ai_usage_logs");
        assertThat(row.get("feature")).isEqualTo("MEMO_ANALYSIS");
        assertThat(((Number) row.get("input_tokens")).longValue()).isEqualTo(100);
        assertThat(((Number) row.get("output_tokens")).longValue()).isEqualTo(50);
        assertThat(row).containsKey("duration_ms");
        assertThat(row.values()).noneMatch(v -> v != null && v.toString().contains(SECRET_MEMO));
        assertThat(output.getAll()).contains("ai call feature=MEMO_ANALYSIS").doesNotContain(SECRET_MEMO);
    }

    // ---------- helpers ----------

    static ApiException catchApi(Runnable r) {
        ApiException e = catchThrowableOfType(ApiException.class, r::run);
        assertThat(e).as("ApiException이 나야 한다").isNotNull();
        return e;
    }

    private ResultActions register(AuthUser as, String key) throws Exception {
        return mvcAs(as, put("/api/ai/key").contentType(MediaType.APPLICATION_JSON)
                .content("{\"apiKey\":\"" + key + "\"}"));
    }

    private ResultActions mvcAs(AuthUser user, MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(req.with(csrf()).with(authentication(
                UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()))));
    }

    private AuthUser save(String loginId) {
        User u = users.save(new User(loginId, loginId + "@example.com", "{noop}x"));
        return new AuthUser(u.getId(), loginId);
    }
}
