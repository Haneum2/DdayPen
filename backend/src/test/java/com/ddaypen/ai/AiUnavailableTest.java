package com.ddaypen.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.ddaypen.ai.AiTestSupport.MockAiProvider;
import com.ddaypen.common.ApiException;
import com.ddaypen.user.User;
import com.ddaypen.user.UserRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * 서비스 기본 AI를 쓸 수 없는 세 가지 설정(끔·월 예산 0·키 없음): 공급자를 부르지 않고 "AI 없이 규칙으로"와 "본인 AI 연동"
 * 선택지만 준다. 설정 값만 바꿔서(코드 수정 없이) 동작이 바뀌는지 본다. 규칙 분석이 끝까지 되는지는 NoteApiTest에서 본다.
 */
class AiUnavailableTest {

    abstract static class Base {

        @Autowired
        AiGateway gateway;

        @Autowired
        MockAiProvider gemini;

        @Autowired
        MockAiProvider gatewayAi;

        @Autowired
        UserRepository users;

        @Autowired
        JdbcTemplate jdbc;

        Long carol;

        @BeforeEach
        void setUp() {
            jdbc.update("delete from users");
            gemini.reset();
            gatewayAi.reset();
            carol = users.save(new User("carol", "carol@example.com", "{noop}x")).getId();
        }

        @Test
        void 공급자를_부르지_않고_규칙으로_계속하기와_본인_AI_연동_선택지만_준다() {
            ApiException e = AiApiTest.catchApi(() -> gateway.call(carol, AiFeature.MEMO_ANALYSIS,
                    new AiProvider.Request("s", "u", 100)));
            assertThat(e.getCode()).isEqualTo("AI_UNAVAILABLE");
            assertThat(e.getExtra().get("options")).isEqualTo(List.of("ASK_MY_AI", "CONTINUE_WITHOUT_AI"));
            assertThat(gemini.keysUsed).isEmpty();
            assertThat(gatewayAi.keysUsed).isEmpty();
            assertThat(gateway.serviceAvailable()).isFalse();
        }
    }

    @Nested
    @SpringBootTest(properties = "ddaypen.ai.default.enabled=false")
    @ActiveProfiles("test")
    @Import(AiTestSupport.class)
    class 서비스_기본_AI를_끄면 extends Base {
    }

    @Nested
    @SpringBootTest(properties = "ddaypen.ai.default.monthly-budget-krw=0")
    @ActiveProfiles("test")
    @Import(AiTestSupport.class)
    class 월_예산을_0으로_두면 extends Base {
    }

    @Nested
    @SpringBootTest(properties = "ddaypen.ai.providers.gemini.api-key=")
    @ActiveProfiles("test")
    @Import(AiTestSupport.class)
    class 키가_없으면 extends Base {
    }

    @Nested
    @SpringBootTest(properties = {"ddaypen.ai.default.provider=GATEWAY", "ddaypen.ai.providers.gateway.api-key="})
    @ActiveProfiles("test")
    @Import(AiTestSupport.class)
    class 게이트웨이를_골랐는데_키가_없으면 extends Base {
    }

    @Nested
    @SpringBootTest(properties = {"ddaypen.ai.default.provider=GATEWAY", "ddaypen.ai.providers.gateway.model="})
    @ActiveProfiles("test")
    @Import(AiTestSupport.class)
    class 게이트웨이를_골랐는데_모델을_안_정했으면 extends Base {
    }
}
