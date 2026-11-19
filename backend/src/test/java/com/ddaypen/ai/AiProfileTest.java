package com.ddaypen.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.PropertiesPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

/**
 * 실제 설정 파일(application.properties, application-demo.properties)을 그대로 읽어 묶는다.
 * 기본 프로필(공개 배포)은 서비스 기본 AI가 꺼져 있고, demo 프로필만 학교 게이트웨이로 켜지며 크레딧 보호 값이 낮다.
 */
class AiProfileTest {

    @Test
    void 기본_프로필에서는_키가_있어도_서비스_기본_AI가_꺼져_있다() throws IOException {
        AiProperties p = bind(Map.of("DDAYPEN_AI_DEFAULT_API_KEY", "k", "DDAYPEN_AI_GATEWAY_API_KEY", "k"), false);
        assertThat(p.defaultAi().enabled()).isFalse();
        assertThat(p.serviceConfigured()).isFalse();
    }

    @Test
    void demo_프로필은_게이트웨이로_켜고_한도를_낮게_둔다() throws IOException {
        AiProperties p = bind(Map.of("DDAYPEN_AI_GATEWAY_API_KEY", "k"), true);
        assertThat(p.defaultAi().enabled()).isTrue();
        assertThat(p.defaultAi().provider()).isEqualTo(AiProvider.Type.GATEWAY);
        assertThat(p.serviceApiKey()).isEqualTo("k");
        assertThat(p.serviceConfigured()).isTrue(); // 키만 넣으면 켜진다(모델은 gpt-6-luna로 정해 둠)
        assertThat(p.providers().gateway().model()).isEqualTo("gpt-6-luna");
        assertThat(p.providers().gateway().reasoningEffort()).isEqualTo("none"); // 추론 모델: 빼면 비싸고 느려짐
        assertThat(p.defaultAi().outputUsdPerMtok()).isPositive(); // billing이 안 오는 계정이라 단가로 추정
        assertThat(p.providers().gateway().baseUrl()).isEqualTo("https://factchat-cloud.mindlogic.ai/v1/gateway");
        assertThat(p.limitOf(AiFeature.MEMO_ANALYSIS)).isLessThan(20);
        assertThat(p.defaultAi().monthlyBudgetKrw()).isLessThan(bind(Map.of(), false).defaultAi().monthlyBudgetKrw());
        assertThat(p.defaultAi().serviceDailyLimit()).isLessThan(1000);
    }

    @Test
    void demo_프로필도_게이트웨이_키가_없으면_규칙_기반만_동작한다() throws IOException {
        assertThat(bind(Map.of(), true).serviceConfigured()).isFalse();
    }

    @Test
    void 본인_키_공급자_세_곳의_모델이_설정돼_있다() throws IOException {
        AiProperties p = bind(Map.of(), false);
        for (AiProvider.Type t : AiKeyService.BYOK) {
            assertThat(p.providers().of(t).model()).as(t.name()).isNotBlank();
        }
        assertThat(p.providers().openai().baseUrl()).startsWith("https://api.openai.com/");
    }

    /** env: 환경 변수 흉내. demo면 application-demo.properties를 위에 얹는다(Spring 프로필과 같은 순서) */
    private static AiProperties bind(Map<String, Object> env, boolean demo) throws IOException {
        StandardEnvironment environment = new StandardEnvironment();
        var sources = environment.getPropertySources();
        sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME); // 실제 환경 변수는 보지 않는다
        sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        sources.addFirst(new MapPropertySource("env", env));
        PropertiesPropertySourceLoader loader = new PropertiesPropertySourceLoader();
        if (demo) {
            for (PropertySource<?> s : loader.load("demo", new ClassPathResource("application-demo.properties"))) {
                sources.addLast(s);
            }
        }
        for (PropertySource<?> s : loader.load("base", new ClassPathResource("application.properties"))) {
            sources.addLast(s);
        }
        return Binder.get(environment).bind("ddaypen.ai", AiProperties.class).get();
    }
}
