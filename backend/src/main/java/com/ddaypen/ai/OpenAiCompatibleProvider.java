package com.ddaypen.ai;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * OpenAI Chat Completions 형식 공급자. 주소만 달리해 두 곳에 쓴다.
 * - OPENAI: api.openai.com, 사용자 본인 키(GPT)
 * - GATEWAY: 학교(국립목포대학교) API Gateway, 서비스 기본 AI(개발·시연용). 경로 끝 "/" 필수, 응답의 billing(실제 비용)을 읽는다
 * 오류 본문은 공급자마다 다르므로 상태 코드로만 바꾼다: 401 AUTH, 402 CREDIT, 403 FORBIDDEN, 429 RATE_LIMIT, 5xx SERVER.
 * 키·입력·응답 원문은 예외 메시지와 로그에 넣지 않는다.
 */
public class OpenAiCompatibleProvider implements AiProvider {

    /** 다시 부르면 나아질 수 있는 상태(공급자 일시 오류·점검). 429·402는 쉬어야 하므로 재시도하지 않는다 */
    private static final Set<Integer> RETRY = Set.of(500, 502, 503, 504);
    /** 게이트웨이는 User-Agent가 비면 Cloudflare가 403(1010)으로 막는다 */
    private static final String USER_AGENT = "DdayPen/1.0";

    private final Type type;
    private final AiProperties.Conn config;
    private final ObjectMapper json;
    private final boolean trailingSlash;
    private final String maxTokensField;
    private final HttpClient http;

    OpenAiCompatibleProvider(Type type, AiProperties.Conn config, ObjectMapper json, boolean trailingSlash,
            String maxTokensField) {
        this.type = type;
        this.config = config;
        this.json = json;
        this.trailingSlash = trailingSlash;
        this.maxTokensField = maxTokensField;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(config.timeoutSeconds())).build();
    }

    @Override
    public Type type() {
        return type;
    }

    @Override
    public String model() {
        return config.model();
    }

    @Override
    public Result complete(String apiKey, Request request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", config.model());
        body.put("messages", List.of(
                Map.of("role", "system", "content", request.system()),
                Map.of("role", "user", "content", request.user())));
        body.put(maxTokensField, request.maxTokens());
        if (!config.reasoningEffort().isBlank()) {
            body.put("reasoning_effort", config.reasoningEffort());
        }
        // JSON 강제(response_format)는 엄격한 스키마가 있어야 해서 쓰지 않는다. 프롬프트로 요청하고 서버가 검증한다
        JsonNode res = send(apiKey, "chat/completions", json.writeValueAsString(body));
        String text = res.path("choices").path(0).path("message").path("content").asString("");
        JsonNode usage = res.path("usage");
        return new Result(text, longOrNull(usage.path("prompt_tokens")), longOrNull(usage.path("completion_tokens")),
                billing(res.path("billing")));
    }

    /** 모델 조회: 키가 맞는지와 모델을 쓸 수 있는지만 본다. 토큰을 쓰지 않는다 */
    @Override
    public void verify(String apiKey) {
        send(apiKey, "models/" + config.model(), null);
    }

    private JsonNode send(String apiKey, String path, String body) {
        String url = config.baseUrl().replaceAll("/+$", "") + "/" + path + (trailingSlash ? "/" : "");
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(config.timeoutSeconds()))
                .header("Authorization", "Bearer " + apiKey)
                .header("User-Agent", USER_AGENT);
        HttpRequest req = body == null ? builder.GET().build()
                : builder.header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        for (int attempt = 0;; attempt++) {
            boolean last = attempt >= config.maxRetries();
            HttpResponse<String> res;
            try {
                res = http.send(req, HttpResponse.BodyHandlers.ofString());
            } catch (IOException e) {
                if (last) {
                    throw new ProviderException("NETWORK", "AI 공급자에 연결하지 못했어요.");
                }
                continue;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ProviderException("NETWORK", "AI 공급자에 연결하지 못했어요.");
            }
            int status = res.statusCode();
            if (status / 100 == 2) {
                try {
                    return json.readTree(res.body());
                } catch (JacksonException e) {
                    throw new ProviderException("OTHER", "AI 응답을 읽지 못했어요.");
                }
            }
            if (!RETRY.contains(status) || last) {
                throw failure(status);
            }
        }
    }

    private static ProviderException failure(int status) {
        return switch (status) {
            case 401 -> new ProviderException("AUTH", "API 키가 올바르지 않거나 꺼져 있어요.");
            case 402 -> new ProviderException("CREDIT", "AI 크레딧이 부족해요.");
            case 403 -> new ProviderException("FORBIDDEN", "이 API 키로는 모델을 쓸 수 없어요.");
            case 429 -> new ProviderException("RATE_LIMIT", "AI 공급자의 사용량 한도에 걸렸어요.");
            default -> new ProviderException(status >= 500 ? "SERVER" : "OTHER", "AI 응답을 받지 못했어요.");
        };
    }

    /** 게이트웨이 응답 최상위 billing(cost_usd·cost_krw·deducted_credit). 크레딧 환산율이 없는 계정은 블록이 없다 */
    private static Billing billing(JsonNode b) {
        if (!b.isObject()) {
            return null;
        }
        return new Billing(decimalOrNull(b.path("cost_usd")), decimalOrNull(b.path("cost_krw")),
                decimalOrNull(b.path("deducted_credit")));
    }

    private static Long longOrNull(JsonNode n) {
        return n.isIntegralNumber() ? n.asLong() : null;
    }

    private static BigDecimal decimalOrNull(JsonNode n) {
        return n.isNumber() ? n.decimalValue() : null;
    }

    /** OPENAI(본인 키)와 GATEWAY(서비스 기본 AI) 두 개를 등록한다 */
    @Configuration
    static class Beans {

        @Bean
        OpenAiCompatibleProvider openAiProvider(AiProperties props, ObjectMapper json) {
            // GPT-5 이후 모델은 max_tokens 대신 max_completion_tokens를 받는다
            return new OpenAiCompatibleProvider(Type.OPENAI, props.providers().openai(), json, false,
                    "max_completion_tokens");
        }

        @Bean
        OpenAiCompatibleProvider gatewayProvider(AiProperties props, ObjectMapper json) {
            // 게이트웨이는 max_tokens를 모델에 맞게 바꿔 준다(문서). 6010(잔액 < 예상액)은 max_tokens도 예상액에 들어간다
            return new OpenAiCompatibleProvider(Type.GATEWAY, props.providers().gateway(), json, true, "max_tokens");
        }
    }
}
