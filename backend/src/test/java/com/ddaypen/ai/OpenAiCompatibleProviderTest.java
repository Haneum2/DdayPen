package com.ddaypen.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * OpenAI 호환 공급자(학교 API Gateway·GPT)를 JDK 내장 HTTP 서버로 만든 모의 서버에 붙여 본다. 실제 API는 부르지 않는다.
 * 오류 본문은 게이트웨이 문서의 형식({"detail": {"code", "message", "data"}})을 그대로 쓴다.
 */
class OpenAiCompatibleProviderTest {

    static final String KEY = "gw-secret-key-0000000000000000-abcd";
    static final ObjectMapper JSON = JsonMapper.builder().build();

    /** 차례로 돌려줄 응답(상태, 본문). 다 쓰면 마지막 것을 되풀이한다 */
    record Reply(int status, String body) {
    }

    record Seen(String method, String path, String auth, String userAgent, String body) {
    }

    HttpServer server;
    List<Reply> replies;
    List<Seen> seen;

    @BeforeEach
    void start() throws IOException {
        replies = new ArrayList<>();
        seen = new ArrayList<>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            seen.add(new Seen(ex.getRequestMethod(), ex.getRequestURI().getPath(),
                    ex.getRequestHeaders().getFirst("Authorization"), ex.getRequestHeaders().getFirst("User-Agent"),
                    new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            Reply r = replies.size() > 1 ? replies.remove(0) : replies.get(0);
            byte[] out = r.body().getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(r.status(), out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    OpenAiCompatibleProvider gateway() {
        return provider(AiProvider.Type.GATEWAY, "/v1/gateway", "", true, "max_tokens");
    }

    OpenAiCompatibleProvider provider(AiProvider.Type type, String path, String effort, boolean slash, String field) {
        String base = "http://127.0.0.1:" + server.getAddress().getPort() + path;
        AiProperties.Conn conn = new AiProperties.Conn("mock-model", "", base, effort, 5, 1);
        return new OpenAiCompatibleProvider(type, conn, JSON, slash, field);
    }

    static final AiProvider.Request REQ = new AiProvider.Request("지시문", "입력", 500, true);

    static final String OK = """
            {"id":"c1","object":"chat.completion","choices":[{"index":0,"message":{"role":"assistant","content":"{\\"ok\\":true}"}}],
             "usage":{"prompt_tokens":120,"completion_tokens":30,"total_tokens":150},
             "billing":{"cost_usd":0.00012,"exchange_rate":1450.5,"exchange_rate_date":"2026-11-19","cost_krw":0.174,
                        "vat_included":true,"credit_conversion_rate":1,"payment_fee_rate":0,"deducted_credit":0.174}}""";

    @Test
    void 정상_응답의_글자_토큰_billing을_읽고_문서대로_요청한다() {
        replies.add(new Reply(200, OK));

        AiProvider.Result r = gateway().complete(KEY, REQ);

        assertThat(r.text()).isEqualTo("{\"ok\":true}");
        assertThat(r.inputTokens()).isEqualTo(120);
        assertThat(r.outputTokens()).isEqualTo(30);
        assertThat(r.billing().costUsd()).isEqualByComparingTo("0.00012");
        assertThat(r.billing().costKrw()).isEqualByComparingTo("0.174");
        assertThat(r.billing().deductedCredit()).isEqualByComparingTo("0.174");

        Seen s = seen.get(0);
        assertThat(s.method()).isEqualTo("POST");
        assertThat(s.path()).isEqualTo("/v1/gateway/chat/completions/"); // 끝의 "/" 필수(문서)
        assertThat(s.auth()).isEqualTo("Bearer " + KEY);
        assertThat(s.userAgent()).isNotBlank(); // 비면 Cloudflare가 403(1010)
        JsonNode body = JSON.readTree(s.body());
        assertThat(body.path("model").asString()).isEqualTo("mock-model");
        assertThat(body.path("max_tokens").asLong()).isEqualTo(500);
        assertThat(body.path("messages").path(0).path("role").asString()).isEqualTo("system");
        assertThat(body.path("messages").path(1).path("content").asString()).isEqualTo("입력");
        assertThat(body.has("reasoning_effort")).isFalse();
        assertThat(body.has("response_format")).isFalse();
    }

    @Test
    void billing이_없는_계정이면_비용은_비워_둔다() {
        replies.add(new Reply(200, """
                {"choices":[{"message":{"content":"답"}}],"usage":{"prompt_tokens":1,"completion_tokens":2}}"""));
        AiProvider.Result r = gateway().complete(KEY, REQ);
        assertThat(r.text()).isEqualTo("답");
        assertThat(r.billing()).isNull();
    }

    @Test
    void 키가_비활성이면_401을_AUTH로_바꾸고_재시도하지_않는다() {
        replies.add(new Reply(401, """
                {"detail":{"code":401,"message":"This API key is disabled. Turn it back on in the console, or use another key.","data":{"reason":"disabled"}}}"""));
        assertCode(() -> gateway().complete(KEY, REQ), "AUTH");
        assertThat(seen).hasSize(1);
    }

    @Test
    void 크레딧_소진과_부족은_402를_CREDIT으로_바꾼다() {
        replies.add(new Reply(402, """
                {"detail":{"code":6004,"message":"Purchased credit quota exceeded"}}"""));
        assertCode(() -> gateway().complete(KEY, REQ), "CREDIT");

        replies.clear();
        replies.add(new Reply(402, """
                {"detail":{"code":6010,"message":"Remaining credit is less than this request's estimated cost.","data":{"available_credit":1.5,"required_credit":2.4}}}"""));
        assertCode(() -> gateway().complete(KEY, REQ), "CREDIT");
        assertThat(seen).hasSize(2); // 402는 재시도하지 않는다
    }

    @Test
    void 속도_제한_429는_RATE_LIMIT로_바꾸고_재시도하지_않는다() {
        replies.add(new Reply(429, """
                {"detail":{"code":6005,"message":"Too many reservation requests. Please try again later."}}"""));
        assertCode(() -> gateway().complete(KEY, REQ), "RATE_LIMIT");
        assertThat(seen).hasSize(1);
    }

    @Test
    void 서버_오류는_설정한_횟수만큼_다시_부르고_그래도_안_되면_SERVER() {
        replies.add(new Reply(503, "{\"detail\":{\"code\":503,\"message\":\"maintenance\"}}"));
        replies.add(new Reply(200, OK));
        assertThat(gateway().complete(KEY, REQ).text()).isEqualTo("{\"ok\":true}");
        assertThat(seen).hasSize(2);

        seen.clear();
        replies.clear();
        replies.add(new Reply(500, "{\"detail\":{\"code\":500,\"message\":\"upstream\"}}"));
        assertCode(() -> gateway().complete(KEY, REQ), "SERVER");
        assertThat(seen).hasSize(2); // 첫 호출 + 재시도 1회
    }

    @Test
    void 연결이_안_되면_NETWORK() {
        OpenAiCompatibleProvider p = gateway();
        server.stop(0);
        assertCode(() -> p.complete(KEY, REQ), "NETWORK");
    }

    @Test
    void GPT는_끝_슬래시_없이_max_completion_tokens와_reasoning_effort를_보내고_모델_조회로_키를_확인한다() {
        replies.add(new Reply(200, OK));
        OpenAiCompatibleProvider gpt = provider(AiProvider.Type.OPENAI, "/v1", "none", false, "max_completion_tokens");

        gpt.complete(KEY, REQ);
        Seen s = seen.get(0);
        assertThat(s.path()).isEqualTo("/v1/chat/completions");
        JsonNode body = JSON.readTree(s.body());
        assertThat(body.path("max_completion_tokens").asLong()).isEqualTo(500);
        assertThat(body.has("max_tokens")).isFalse();
        assertThat(body.path("reasoning_effort").asString()).isEqualTo("none");

        replies.clear();
        replies.add(new Reply(200, "{\"id\":\"mock-model\",\"object\":\"model\"}"));
        gpt.verify(KEY);
        assertThat(seen.get(1).method()).isEqualTo("GET");
        assertThat(seen.get(1).path()).isEqualTo("/v1/models/mock-model");

        replies.clear();
        replies.add(new Reply(401, "{\"error\":{\"message\":\"Incorrect API key\"}}"));
        assertCode(() -> gpt.verify(KEY), "AUTH");
    }

    @Test
    void 예외_메시지와_설정_문자열에_키가_없다() {
        replies.add(new Reply(401, "{\"detail\":{\"code\":401,\"message\":\"Invalid API key\"}}"));
        AiProvider.ProviderException e = catchThrowableOfType(AiProvider.ProviderException.class,
                () -> gateway().complete(KEY, REQ));
        assertThat(e.getMessage()).doesNotContain(KEY);
        AiProperties.Conn conn = new AiProperties.Conn("m", KEY, "http://x", "", 5, 1);
        assertThat(conn.toString()).doesNotContain(KEY);
    }

    static void assertCode(Runnable call, String code) {
        AiProvider.ProviderException e = catchThrowableOfType(AiProvider.ProviderException.class, call::run);
        assertThat(e).as("ProviderException이 나야 한다").isNotNull();
        assertThat(e.code()).isEqualTo(code);
    }
}
