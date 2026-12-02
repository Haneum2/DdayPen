package com.ddaypen.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** Brevo 발송기를 JDK 내장 HTTP 서버(모의 Brevo)에 붙여 본다. 실제 API는 부르지 않는다. 발송 방식 설정 검사도 함께 */
class BrevoEmailSenderTest {

    static final String KEY = "xkeysib-test-0000000000000000-abcd";
    static final ObjectMapper JSON = JsonMapper.builder().build();

    HttpServer server;
    AtomicInteger status = new AtomicInteger(201);
    AtomicReference<String> path = new AtomicReference<>();
    AtomicReference<String> apiKey = new AtomicReference<>();
    AtomicReference<String> body = new AtomicReference<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            path.set(ex.getRequestURI().getPath());
            apiKey.set(ex.getRequestHeaders().getFirst("api-key"));
            body.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] out = "{\"messageId\":\"<m1@brevo>\"}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(status.get(), out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    MailProperties props(String provider, String key, String from) {
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v3/smtp/email";
        return new MailProperties(provider, from, "디데이펜", key, url, 5, 5, 20, 250);
    }

    @Test
    void 키를_헤더로_보내고_발신자_받는사람_제목_본문을_JSON으로_보낸다() {
        new BrevoEmailSender(props("brevo", KEY, "noreply@ddaypen.test"), JSON)
                .send("student@example.com", "[디데이펜] 이메일 인증", "링크 https://x/verify-email?token=abc");

        assertThat(path.get()).isEqualTo("/v3/smtp/email");
        assertThat(apiKey.get()).isEqualTo(KEY);
        JsonNode sent = JSON.readTree(body.get());
        assertThat(sent.path("sender").path("email").asString()).isEqualTo("noreply@ddaypen.test");
        assertThat(sent.path("sender").path("name").asString()).isEqualTo("디데이펜");
        assertThat(sent.path("to").get(0).path("email").asString()).isEqualTo("student@example.com");
        assertThat(sent.path("subject").asString()).isEqualTo("[디데이펜] 이메일 인증");
        assertThat(sent.path("textContent").asString()).contains("verify-email?token=abc");
        assertThat(body.get()).doesNotContain(KEY);
    }

    @Test
    void 실패하면_상태_코드만_알리고_키와_주소는_드러내지_않는다() {
        status.set(401);
        EmailSender.SendFailed e = catchThrowableOfType(EmailSender.SendFailed.class,
                () -> new BrevoEmailSender(props("brevo", KEY, "noreply@ddaypen.test"), JSON)
                        .send("student@example.com", "제목", "본문 token=abc"));
        assertThat(e.getMessage()).isEqualTo("status=401").doesNotContain(KEY).doesNotContain("student@example.com");
    }

    @Test
    void 발송_방식_설정을_검사하고_키는_toString에_없다() {
        assertThatThrownBy(() -> props("smtp", "", "")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> props("brevo", "", "noreply@ddaypen.test")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> props("brevo", KEY, "")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining(KEY);
        assertThat(props("brevo", KEY, "a@b.c").toString()).doesNotContain(KEY);
    }

    @Test
    void prod에서는_로그_발송기로_시작할_수_없다() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");
        assertThatThrownBy(() -> new LoggingEmailSender(prod)).isInstanceOf(IllegalStateException.class);
        new LoggingEmailSender(new MockEnvironment()); // 개발은 됨
    }
}
