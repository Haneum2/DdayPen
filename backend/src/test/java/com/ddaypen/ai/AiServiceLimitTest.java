package com.ddaypen.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.ddaypen.ai.AiTestSupport.MockAiProvider;
import com.ddaypen.ai.AiTestSupport.MutableClock;
import com.ddaypen.user.User;
import com.ddaypen.user.UserRepository;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** 서비스 전체 하루 상한(모든 사용자 합). 설정 값 2로 바꿔 넣고 확인한다 */
@SpringBootTest(properties = "ddaypen.ai.default.service-daily-limit=2")
@ActiveProfiles("test")
@Import(AiTestSupport.class)
class AiServiceLimitTest {

    @Autowired
    AiGateway gateway;

    @Autowired
    MockAiProvider gemini;

    @Autowired
    MutableClock clock;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 서비스_전체_하루_상한에_닿으면_한도가_남은_사용자도_막고_다음_날_풀린다() {
        jdbc.update("delete from users");
        gemini.reset();
        clock.now = Instant.parse("2026-11-18T03:00:00Z");
        AiProvider.Request req = new AiProvider.Request("s", "u", 100);
        Long a = users.save(new User("aa1", "a@example.com", "{noop}x")).getId();
        Long b = users.save(new User("bb1", "b@example.com", "{noop}x")).getId();
        Long c = users.save(new User("cc1", "c@example.com", "{noop}x")).getId();

        gateway.call(a, AiFeature.MEMO_ANALYSIS, req);
        gateway.call(b, AiFeature.MEMO_ANALYSIS, req);
        assertThat(AiApiTest.catchApi(() -> gateway.call(c, AiFeature.MEMO_ANALYSIS, req)).getCode()).isEqualTo("AI_SERVICE_LIMIT");

        clock.now = Instant.parse("2026-11-18T15:00:00Z"); // 한국 시간 11/19 0시
        gateway.call(c, AiFeature.MEMO_ANALYSIS, req);
        assertThat(gemini.keysUsed).hasSize(3);
    }
}
