package com.ddaypen.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.ddaypen.ai.AiTestSupport.MockAiProvider;
import com.ddaypen.common.ApiException;
import com.ddaypen.user.User;
import com.ddaypen.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** 서비스 키가 설정되지 않으면 무료 AI만 "사용 불가"로 막는다(앱과 규칙 기반 기능은 그대로) */
@SpringBootTest(properties = "ddaypen.ai.service-api-key=")
@ActiveProfiles("test")
@Import(AiTestSupport.class)
class AiUnavailableTest {

    @Autowired
    AiGateway gateway;

    @Autowired
    MockAiProvider provider;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 서비스_키가_없으면_선택지와_함께_사용_불가() {
        jdbc.update("delete from users");
        provider.reset();
        Long id = users.save(new User("carol", "carol@example.com", "{noop}x")).getId();

        ApiException e = AiApiTest.catchApi(() -> gateway.call(id, AiFeature.MEMO_ANALYSIS,
                new AiProvider.Request("s", "u", 100)));
        assertThat(e.getCode()).isEqualTo("AI_UNAVAILABLE");
        assertThat(e.getExtra()).containsKey("options");
        assertThat(provider.keysUsed).isEmpty();
    }
}
