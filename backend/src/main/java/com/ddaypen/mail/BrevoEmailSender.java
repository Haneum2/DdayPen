package com.ddaypen.mail;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * provider=brevo: Brevo 트랜잭션 메일 API(HTTPS). Render 무료 플랜은 SMTP 포트(465·587)가 막혀 있어 API로 보낸다.
 * 키는 요청 헤더에만 쓰고, 실패해도 상태 코드만 알린다(키·받는 주소·본문은 예외·로그에 넣지 않음).
 */
@Component
@ConditionalOnProperty(name = "ddaypen.mail.provider", havingValue = "brevo")
public class BrevoEmailSender implements EmailSender {

    private final MailProperties props;
    private final ObjectMapper json;
    private final HttpClient http;

    public BrevoEmailSender(MailProperties props, ObjectMapper json) {
        this.props = props;
        this.json = json;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(props.timeoutSeconds())).build();
    }

    @Override
    public void send(String to, String subject, String body) {
        String payload = json.writeValueAsString(Map.of(
                "sender", Map.of("name", props.fromName(), "email", props.from()),
                "to", List.of(Map.of("email", to)),
                "subject", subject,
                "textContent", body));
        HttpRequest req = HttpRequest.newBuilder(URI.create(props.brevoUrl()))
                .timeout(Duration.ofSeconds(props.timeoutSeconds()))
                .header("api-key", props.brevoApiKey())
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();
        HttpResponse<Void> res;
        try {
            res = http.send(req, HttpResponse.BodyHandlers.discarding());
        } catch (IOException e) {
            throw new SendFailed("network " + e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SendFailed("interrupted");
        }
        if (res.statusCode() / 100 != 2) {
            throw new SendFailed("status=" + res.statusCode());
        }
    }
}
