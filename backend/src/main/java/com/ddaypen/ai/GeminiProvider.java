package com.ddaypen.ai;

import com.google.genai.Client;
import com.google.genai.errors.ApiException;
import com.google.genai.errors.GenAiIOException;
import com.google.genai.types.Content;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.GenerateContentResponse;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import com.google.genai.types.Part;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Gemini API 공급자(서비스 기본 AI 무료 티어, 사용자 본인 키). Google 공식 Java SDK(google-genai)를 쓴다.
 * 429(분당 한도 rate_limit_exceeded, 일일 쿼터 quota_exceeded)는 SDK에서 재시도하지 않고 RATE_LIMIT로 넘긴다.
 * 게이트웨이가 받아서 서비스 기본 AI를 잠시 닫는다.
 */
@Component
public class GeminiProvider implements AiProvider {

    private static final Logger log = LoggerFactory.getLogger(GeminiProvider.class);

    private final AiProperties.Conn config;

    public GeminiProvider(AiProperties props) {
        this.config = props.providers().gemini();
    }

    @Override
    public Type type() {
        return Type.GEMINI;
    }

    @Override
    public String model() {
        return config.model();
    }

    @Override
    public Result complete(String apiKey, Request request) {
        return withClient(apiKey, client -> {
            GenerateContentConfig.Builder builder = GenerateContentConfig.builder()
                    .systemInstruction(Content.fromParts(Part.fromText(request.system())))
                    .maxOutputTokens((int) request.maxTokens());
            if (request.json()) {
                builder.responseMimeType("application/json"); // JSON 응답 모드
            }
            GenerateContentConfig params = builder.build();
            GenerateContentResponse response = client.models.generateContent(config.model(), request.user(), params);
            Long in = response.usageMetadata().flatMap(u -> u.promptTokenCount()).map(Integer::longValue).orElse(null);
            Long out = response.usageMetadata().flatMap(u -> u.candidatesTokenCount()).map(Integer::longValue).orElse(null);
            return new Result(response.text() == null ? "" : response.text(), in, out);
        });
    }

    @Override
    public void verify(String apiKey) {
        withClient(apiKey, client -> client.models.get(config.model(), null));
    }

    private <T> T withClient(String apiKey, Function<Client, T> call) {
        HttpOptions http = HttpOptions.builder()
                .timeout(config.timeoutSeconds() * 1000) // 밀리초
                .retryOptions(HttpRetryOptions.builder()
                        .attempts(config.maxRetries() + 1) // 첫 호출 포함
                        .httpStatusCodes(500, 503, 504)) // 429는 재시도하지 않는다(쉬어야 함)
                .build();
        try (Client client = Client.builder().apiKey(apiKey).httpOptions(http).build()) {
            return call.apply(client);
        } catch (ApiException e) {
            // 거절 이유를 남긴다(상태·Gemini 오류 문구 앞부분만, 키 형태는 가림). 요청 원문은 오류 문구에 들어가지 않는다
            log.warn("gemini rejected status={} {} reason={}", e.code(), e.status(), safeReason(e.message()));
            throw classify(e.code(), e.message());
        } catch (GenAiIOException e) {
            throw new ProviderException("NETWORK", "AI 공급자에 연결하지 못했어요.");
        }
    }

    /** Gemini는 틀린 키에 401이 아니라 400(API_KEY_INVALID, "API key not valid")을 준다 */
    static ProviderException classify(int code, String message) {
        String m = message == null ? "" : message;
        if (code == 401 || (code == 400 && (m.contains("API key not valid") || m.contains("API_KEY_INVALID")))) {
            return new ProviderException("AUTH", "API 키가 올바르지 않아요.");
        }
        return switch (code) {
            case 403 -> new ProviderException("FORBIDDEN", "이 API 키로는 모델을 쓸 수 없어요.");
            case 429 -> new ProviderException("RATE_LIMIT", "AI 공급자의 사용량 한도에 걸렸어요.");
            default -> new ProviderException(code >= 500 ? "SERVER" : "OTHER", "AI 응답을 받지 못했어요.");
        };
    }

    static String safeReason(String message) {
        if (message == null) {
            return "";
        }
        String s = message.replaceAll("AIza[0-9A-Za-z_-]+", "AIza***").replaceAll("\\s+", " ").trim();
        return s.length() > 200 ? s.substring(0, 200) + "…" : s;
    }
}
