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

/**
 * AI 호출 경로: 본인 키 → 서비스 기본 AI(무료 티어) → 선택지 응답. 하루 한도·서비스 전체 상한·월 예산·429 잠시 닫힘·
 * 개인정보 가리기·키 암호화·권한·기록. 공급자는 모의 구현(Gemini 자리·Claude 자리). 수치는 모두 설정 값으로 바꿔 넣었다.
 */
@SpringBootTest(properties = {
        "ddaypen.ai.daily-limit.memo-analysis=2",
        "ddaypen.ai.daily-limit.task-phrasing=1",
        "ddaypen.ai.default.cooldown-seconds=600",
        "ddaypen.ai.default.monthly-budget-krw=100",
        "ddaypen.ai.default.input-usd-per-mtok=0.10"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(AiTestSupport.class)
@ExtendWith(OutputCaptureExtension.class)
class AiApiTest {

    static final String ALICE_KEY = "sk-ant-api03-alice-secret-0000000000-a1b2";
    static final String SECRET_MEMO = "교수님이 3장 서술형 낸다고 하심 - 비밀 메모";
    static final AiProvider.Request REQ = new AiProvider.Request("지시문", SECRET_MEMO, 1000);
    static final List<String> ALL_OPTIONS = List.of("RETRY_TOMORROW", "ASK_MY_AI", "CONTINUE_WITHOUT_AI");

    @Autowired
    MockMvc mvc;

    @Autowired
    AiGateway gateway;

    @Autowired
    MockAiProvider gemini;

    @Autowired
    MockAiProvider claude;

    @Autowired
    MockAiProvider gpt;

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
        jdbc.update("delete from users"); // 키·기록·과목·메모는 cascade로 함께 지워진다
        gemini.reset();
        claude.reset();
        gpt.reset();
        clock.now = Instant.parse("2026-11-19T03:00:00Z");
        gateway.reopenService(); // 앞 테스트가 걸어 둔 "잠시 닫힘"을 푼다
        alice = save("alice");
        bob = save("bob");
    }

    // ---------- 호출 경로 ----------

    @Test
    void 본인_키가_없으면_서비스_기본_AI로_있으면_본인_키로_부른다() throws Exception {
        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);
        register(alice, ALICE_KEY).andExpect(status().isOk());
        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);

        assertThat(gemini.keysUsed).containsExactly("test-default-key");
        assertThat(claude.keysUsed).containsExactly(ALICE_KEY);
        assertThat(jdbc.queryForList("select key_source || ':' || provider from ai_usage_logs order by id", String.class))
                .containsExactly("SERVICE:GEMINI", "USER:ANTHROPIC");
    }

    // ---------- 본인 키 공급자: Claude · Gemini · GPT ----------

    static final String GPT_KEY = "sk-proj-alice-gpt-key-0000000000-q1w2";
    static final String GEMINI_KEY = "AIzaSyBob-gemini-key-00000000000-x9";

    @Test
    void 본인_키는_고른_공급자로_확인하고_그_공급자로_부른다() throws Exception {
        registerAs(alice, "OPENAI", GPT_KEY).andExpect(status().isOk())
                .andExpect(jsonPath("$.ownKey.provider").value("OPENAI"))
                .andExpect(jsonPath("$.ownKey.last4").value("q1w2"))
                .andExpect(jsonPath("$.ownKeyProviders").value(org.hamcrest.Matchers.contains("ANTHROPIC", "GEMINI", "OPENAI")));
        registerAs(bob, "GEMINI", GEMINI_KEY).andExpect(status().isOk());

        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);
        gateway.call(bob.id(), AiFeature.MEMO_ANALYSIS, REQ);

        assertThat(gpt.keysUsed).containsExactly(GPT_KEY);
        assertThat(gemini.keysUsed).containsExactly(GEMINI_KEY); // 서비스 키가 아니라 본인 키
        assertThat(gpt.requests.get(0).user()).isEqualTo(SECRET_MEMO); // 본인 키는 가리지 않는다(지금과 같음)
        assertThat(jdbc.queryForList("select key_source || ':' || provider from ai_usage_logs order by id", String.class))
                .containsExactly("USER:OPENAI", "USER:GEMINI");
    }

    @Test
    void 키_앞부분이_고른_공급자와_다르면_확인_호출_전에_알린다() throws Exception {
        registerAs(alice, "OPENAI", ALICE_KEY).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AI_KEY_PROVIDER_MISMATCH"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Claude")));
        registerAs(alice, "ANTHROPIC", GEMINI_KEY).andExpect(jsonPath("$.code").value("AI_KEY_PROVIDER_MISMATCH"));
        registerAs(alice, "GATEWAY", "gw-anything-0000000000000000").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AI_KEY_PROVIDER")); // 게이트웨이는 서비스 전용
        mvcAs(alice, get("/api/ai/status")).andExpect(jsonPath("$.ownKey").doesNotExist());
    }

    @Test
    void 공급자를_안_보내면_예전처럼_Claude로_등록한다() throws Exception {
        register(alice, ALICE_KEY).andExpect(jsonPath("$.ownKey.provider").value("ANTHROPIC"));
    }

    @Test
    void 본인_GPT_키가_한도나_크레딧에_걸리면_본인_키_한도로_알린다() throws Exception {
        registerAs(alice, "OPENAI", GPT_KEY).andExpect(status().isOk());
        gpt.failCode = "CREDIT";
        assertThat(catchApi(() -> gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ)).getCode()).isEqualTo("AI_OWN_KEY_LIMIT");
        gpt.failCode = "AUTH";
        assertThat(catchApi(() -> gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ)).getCode()).isEqualTo("AI_KEY_REJECTED");
        assertThat(gateway.serviceAvailable()).isTrue(); // 본인 키 문제로 서비스 AI를 닫지 않는다
    }

    // ---------- 공급자 429 → 한도 소진 선택지 + 잠시 닫힘 ----------

    @Test
    void 공급자가_429를_주면_한도_소진_선택지로_바꾸고_잠시_다시_부르지_않는다() {
        gemini.failCode = "RATE_LIMIT";
        ApiException e = catchApi(() -> gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ));
        assertThat(e.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(e.getCode()).isEqualTo("AI_PROVIDER_LIMIT");
        assertThat(e.getExtra()).isEqualTo(Map.of("options", ALL_OPTIONS));

        // 닫혀 있는 동안은 공급자를 부르지 않고 바로 같은 응답(다른 사용자도)
        gemini.failCode = null;
        assertThat(catchApi(() -> gateway.call(bob.id(), AiFeature.TASK_PHRASING, REQ)).getCode()).isEqualTo("AI_PROVIDER_LIMIT");
        assertThat(gemini.keysUsed).hasSize(1);

        clock.plus(Duration.ofSeconds(601)); // 설정한 600초가 지나면 다시 연다
        gateway.call(bob.id(), AiFeature.TASK_PHRASING, REQ);
        assertThat(gemini.keysUsed).hasSize(2);
    }

    @Test
    void 본인_키_사용자는_서비스_기본_AI가_닫히거나_한도를_다_써도_영향받지_않는다() throws Exception {
        gemini.failCode = "RATE_LIMIT";
        catchApi(() -> gateway.call(bob.id(), AiFeature.MEMO_ANALYSIS, REQ)); // 서비스 기본 AI 닫힘

        register(alice, ALICE_KEY).andExpect(status().isOk());
        for (int i = 0; i < 5; i++) { // 하루 한도(1회)도 넘게
            gateway.call(alice.id(), AiFeature.TASK_PHRASING, REQ);
        }
        assertThat(claude.keysUsed).hasSize(5).containsOnly(ALICE_KEY);
    }

    // ---------- 사용자별 하루 한도 ----------

    @Test
    void 하루_한도를_넘으면_선택지_세_개와_함께_막고_다음_날_다시_쓸_수_있다() {
        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);
        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);

        ApiException e = catchApi(() -> gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ));
        assertThat(e.getCode()).isEqualTo("AI_DAILY_LIMIT");
        assertThat(e.getExtra()).isEqualTo(Map.of("options", ALL_OPTIONS));
        assertThat(gemini.keysUsed).hasSize(2); // 막힌 호출은 공급자까지 가지 않는다

        gateway.call(alice.id(), AiFeature.TASK_PHRASING, REQ); // 기능별로 따로
        gateway.call(bob.id(), AiFeature.MEMO_ANALYSIS, REQ); // 사용자별로 따로

        clock.now = Instant.parse("2026-11-19T15:00:00Z"); // 한국 시간 11/20 0시
        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);
    }

    @Test
    void 실패한_호출은_한도에_세지_않고_기록에는_남는다() {
        gemini.failCode = "SERVER";
        ApiException e = catchApi(() -> gateway.call(alice.id(), AiFeature.TASK_PHRASING, REQ));
        assertThat(e.getCode()).isEqualTo("AI_FAILED");
        assertThat(e.getExtra()).isEqualTo(Map.of("options", List.of("CONTINUE_WITHOUT_AI")));

        gemini.failCode = null;
        gateway.call(alice.id(), AiFeature.TASK_PHRASING, REQ); // 한도 1회가 아직 남아 있다
        assertThat(jdbc.queryForList("select success from ai_usage_logs order by id", Boolean.class)).containsExactly(false, true);
    }

    // ---------- 월 예산 ----------

    @Test
    void 월_예산에_닿으면_무료_호출만_멈추고_본인_키와_다음_달은_된다() throws Exception {
        gemini.inputTokens = 100_000_000; // 1억 토큰 × $0.10/100만 × 1400원 = 14,000원 > 예산 100원
        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);
        gemini.inputTokens = 100;

        assertThat(catchApi(() -> gateway.call(bob.id(), AiFeature.MEMO_ANALYSIS, REQ)).getCode()).isEqualTo("AI_BUDGET_EXHAUSTED");
        register(bob, "sk-ant-api03-bob-own-key-000000000000-z9y8").andExpect(status().isOk());
        gateway.call(bob.id(), AiFeature.MEMO_ANALYSIS, REQ);
        mvcAs(alice, get("/api/ai/status")).andExpect(jsonPath("$.budgetExhausted").value(true))
                .andExpect(jsonPath("$.serviceAvailable").value(false));

        clock.plus(Duration.ofDays(20)); // 12월
        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);
    }

    // ---------- 개인정보 가리기 ----------

    @Test
    void 서비스_기본_AI로_보낼_때만_전화번호_이메일_주민번호를_가린다() throws Exception {
        String memo = "조교 연락처 010-1234-5678, ta@univ.ac.kr / 주민번호 900101-1234567 적지 말 것";
        AiProvider.Request req = new AiProvider.Request("지시문", memo, 100);

        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, req);
        String sent = gemini.requests.get(0).user();
        assertThat(sent).doesNotContain("010-1234-5678", "ta@univ.ac.kr", "900101-1234567")
                .contains("[전화번호]", "[이메일]", "[주민등록번호]");

        register(bob, "sk-ant-api03-bob-own-key-000000000000-z9y8").andExpect(status().isOk());
        gateway.call(bob.id(), AiFeature.MEMO_ANALYSIS, req);
        assertThat(claude.requests.get(0).user()).isEqualTo(memo); // 본인 키는 사용자가 고른 공급자라 그대로
    }

    // ---------- 본인 키 등록·암호화 ----------

    @Test
    void 키는_암호화해_저장하고_응답에는_끝_4자리만_보인다(CapturedOutput output) throws Exception {
        String body = register(alice, ALICE_KEY)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownKey.provider").value("ANTHROPIC"))
                .andExpect(jsonPath("$.ownKey.last4").value("a1b2"))
                .andExpect(jsonPath("$.serviceProvider").value("GEMINI"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain(ALICE_KEY);
        assertThat(jdbc.queryForObject("select encrypted_key from user_ai_keys", String.class))
                .doesNotContain(ALICE_KEY).doesNotContain("alice-secret");

        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);
        assertThat(claude.keysUsed).containsExactly(ALICE_KEY); // 복호화한 키로 불렀다
        assertThat(output.getAll()).doesNotContain(ALICE_KEY).doesNotContain("test-default-key");
    }

    @Test
    void 확인_호출이_실패하면_저장하지_않고_이유를_알린다() throws Exception {
        claude.verifyFailCode = "AUTH";
        register(alice, ALICE_KEY).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AI_KEY_INVALID"));
        claude.verifyFailCode = "FORBIDDEN";
        register(alice, ALICE_KEY).andExpect(jsonPath("$.code").value("AI_KEY_FORBIDDEN"));
        claude.verifyFailCode = "NETWORK";
        register(alice, ALICE_KEY).andExpect(status().isServiceUnavailable());
        claude.verifyFailCode = null;
        register(alice, "짧은키").andExpect(jsonPath("$.code").value("AI_KEY_FORMAT"));
        assertThat(jdbc.queryForObject("select count(*) from user_ai_keys", Integer.class)).isZero();
    }

    @Test
    void 저장한_키를_풀지_못하면_500_대신_다시_등록하라고_알린다() throws Exception {
        // 마스터 키(DDAYPEN_AI_KEY_SECRET)가 바뀐 상황: 저장된 암호문을 풀 수 없다(점검 2026-11-19, 전에는 500)
        register(alice, ALICE_KEY).andExpect(status().isOk());
        jdbc.update("update user_ai_keys set encrypted_key = 'v1:깨진값'");

        ApiException e = catchApi(() -> gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ));
        assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(e.getCode()).isEqualTo("AI_KEY_UNREADABLE");
        assertThat(e.getExtra()).isEqualTo(Map.of("options", List.of("CONTINUE_WITHOUT_AI")));
        assertThat(claude.keysUsed).isEmpty();
        mvcAs(alice, delete("/api/ai/key")).andExpect(status().isOk()); // 복구: 지우고 다시 등록
        register(alice, ALICE_KEY).andExpect(status().isOk());
    }

    @Test
    void 등록한_키가_나중에_거절되면_다시_등록하라고_알린다() throws Exception {
        register(alice, ALICE_KEY).andExpect(status().isOk());
        claude.failCode = "AUTH";
        assertThat(catchApi(() -> gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ)).getCode()).isEqualTo("AI_KEY_REJECTED");
    }

    // ---------- 권한 ----------

    @Test
    void 키와_상태는_본인_것만_보이고_지울_수_있다() throws Exception {
        register(alice, ALICE_KEY).andExpect(status().isOk());
        mvcAs(bob, get("/api/ai/status")).andExpect(jsonPath("$.ownKey").doesNotExist());
        mvcAs(bob, delete("/api/ai/key")).andExpect(status().isOk());
        mvcAs(alice, get("/api/ai/status")).andExpect(jsonPath("$.ownKey.last4").value("a1b2"));
        mvcAs(alice, delete("/api/ai/key")).andExpect(jsonPath("$.ownKey").doesNotExist());
    }

    @Test
    void 로그인하지_않으면_401() throws Exception {
        mvc.perform(get("/api/ai/status")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/ai/key").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"apiKey\":\"" + ALICE_KEY + "\"}")).andExpect(status().isUnauthorized());
    }

    // ---------- 기록 ----------

    @Test
    void 호출마다_기능_토큰_소요시간을_남기고_원문은_어디에도_남기지_않는다(CapturedOutput output) {
        gateway.call(alice.id(), AiFeature.MEMO_ANALYSIS, REQ);
        Map<String, Object> row = jdbc.queryForMap("select * from ai_usage_logs");
        assertThat(row.get("feature")).isEqualTo("MEMO_ANALYSIS");
        assertThat(((Number) row.get("input_tokens")).longValue()).isEqualTo(100);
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
        return mvcAs(as, put("/api/ai/key").contentType(MediaType.APPLICATION_JSON).content("{\"apiKey\":\"" + key + "\"}"));
    }

    private ResultActions registerAs(AuthUser as, String provider, String key) throws Exception {
        return mvcAs(as, put("/api/ai/key").contentType(MediaType.APPLICATION_JSON)
                .content("{\"provider\":\"" + provider + "\",\"apiKey\":\"" + key + "\"}"));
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
