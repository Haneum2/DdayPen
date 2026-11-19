package com.ddaypen.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.PermissionDeniedException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Claude(Anthropic) 공급자: 사용자 본인 키(BYOK)용. 공식 Java SDK(anthropic-java)로 Messages API를 부른다.
 * 키마다 클라이언트를 만들고 호출이 끝나면 닫는다(사용자 키가 섞이지 않게).
 */
@Component
public class AnthropicProvider implements AiProvider {

    private final AiProperties.Conn config;

    public AnthropicProvider(AiProperties props) {
        this.config = props.providers().anthropic();
    }

    @Override
    public Type type() {
        return Type.ANTHROPIC;
    }

    @Override
    public String model() {
        return config.model();
    }

    @Override
    public Result complete(String apiKey, Request request) {
        return withClient(apiKey, client -> {
            MessageCreateParams params = MessageCreateParams.builder()
                    .model(config.model())
                    .maxTokens(request.maxTokens())
                    .system(request.system())
                    .addUserMessage(request.user())
                    .build();
            Message response = client.messages().create(params);
            String text = response.content().stream()
                    .flatMap(block -> block.text().stream())
                    .map(t -> t.text())
                    .collect(Collectors.joining());
            return new Result(text, response.usage().inputTokens(), response.usage().outputTokens());
        });
    }

    /** 모델 조회: 키가 맞는지와 모델을 쓸 수 있는지만 본다. 토큰을 쓰지 않는다 */
    @Override
    public void verify(String apiKey) {
        withClient(apiKey, client -> client.models().retrieve(config.model()));
    }

    private <T> T withClient(String apiKey, Function<AnthropicClient, T> call) {
        AnthropicClient client = AnthropicOkHttpClient.builder()
                .apiKey(apiKey)
                .timeout(java.time.Duration.ofSeconds(config.timeoutSeconds()))
                .maxRetries(config.maxRetries())
                .build();
        try {
            return call.apply(client);
        } catch (UnauthorizedException e) {
            throw new ProviderException("AUTH", "API 키가 올바르지 않아요.");
        } catch (PermissionDeniedException e) {
            throw new ProviderException("FORBIDDEN", "이 API 키로는 모델을 쓸 수 없어요.");
        } catch (RateLimitException e) {
            throw new ProviderException("RATE_LIMIT", "AI 공급자의 사용량 한도에 걸렸어요.");
        } catch (AnthropicServiceException e) {
            throw new ProviderException(e.statusCode() >= 500 ? "SERVER" : "OTHER", "AI 응답을 받지 못했어요.");
        } catch (AnthropicIoException e) {
            throw new ProviderException("NETWORK", "AI 공급자에 연결하지 못했어요.");
        } finally {
            client.close();
        }
    }
}
