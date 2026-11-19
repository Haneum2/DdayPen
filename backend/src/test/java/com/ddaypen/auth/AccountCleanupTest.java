package com.ddaypen.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.ddaypen.user.User;
import com.ddaypen.user.UserRepository;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** 미인증 계정 자동 삭제(15일)와 만료 토큰 정리. 예약 작업이 부르는 메서드를 직접 부른다 */
@SpringBootTest
@ActiveProfiles("test")
class AccountCleanupTest {

    @Autowired
    AccountCleanup cleanup;

    @Autowired
    UserRepository users;

    @Autowired
    AuthTokenRepository tokens;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 가입_후_15일이_지나도록_인증하지_않은_계정만_지우고_만료_토큰도_정리한다() {
        jdbc.update("delete from users");
        Instant now = Instant.now();
        User old = user("oldone", false, now.minus(Duration.ofDays(16)));
        User recent = user("recent", false, now.minus(Duration.ofDays(14)));
        User verified = user("verified", true, now.minus(Duration.ofDays(60)));
        tokens.save(new AuthToken(old, AuthToken.Type.EMAIL_VERIFY, "h1", now.minus(Duration.ofDays(16))));
        tokens.save(new AuthToken(verified, AuthToken.Type.PASSWORD_RESET, "h2", now.minus(Duration.ofHours(2)))); // 30분짜리, 만료
        tokens.save(new AuthToken(recent, AuthToken.Type.EMAIL_VERIFY, "h3", now.minus(Duration.ofHours(1)))); // 24시간짜리, 유효

        cleanup.run();

        assertThat(jdbc.queryForList("select login_id from users order by login_id", String.class))
                .containsExactly("recent", "verified"); // 14일째 미인증은 아직, 인증한 계정은 오래돼도 그대로
        assertThat(jdbc.queryForList("select token_hash from auth_tokens", String.class)).isEqualTo(List.of("h3"));
    }

    private User user(String loginId, boolean verified, Instant createdAt) {
        User u = new User(loginId, loginId + "@example.com", "{noop}x");
        if (verified) {
            u.verifyEmail();
        }
        u = users.save(u);
        jdbc.update("update users set created_at = ? where id = ?", Timestamp.from(createdAt), u.getId());
        return u;
    }
}
