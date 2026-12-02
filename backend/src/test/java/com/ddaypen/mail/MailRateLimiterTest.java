package com.ddaypen.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ddaypen.common.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class MailRateLimiterTest {

    Instant now = Instant.parse("2026-12-02T00:00:00Z");
    Clock clock = new Clock() {
        public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(java.time.ZoneId zone) { return this; }
        public Instant instant() { return now; }
    };

    MailRateLimiter limiter(int perEmail, int perIp, int daily) {
        return new MailRateLimiter(new MailProperties("log", "", "디데이펜", "", "http://x", 5, perEmail, perIp, daily), clock);
    }

    @Test
    void 이메일당_시간당_횟수를_넘으면_429이고_1시간이_지나면_풀린다() {
        MailRateLimiter l = limiter(2, 100, 100);
        l.checkRequest("A@example.com", "1.1.1.1");
        l.checkRequest("a@example.com", "2.2.2.2"); // 대소문자 무시, IP가 달라도 같은 이메일
        assertThatThrownBy(() -> l.checkRequest("a@example.com", "3.3.3.3"))
                .isInstanceOf(ApiException.class).hasFieldOrPropertyWithValue("code", "MAIL_RATE_LIMITED");
        l.checkRequest("b@example.com", "3.3.3.3"); // 다른 이메일은 됨

        now = now.plus(Duration.ofMinutes(61));
        l.checkRequest("a@example.com", "1.1.1.1");
    }

    @Test
    void IP당_시간당_횟수를_넘으면_429() {
        MailRateLimiter l = limiter(100, 2, 100);
        l.checkRequest("a@example.com", "1.1.1.1");
        l.checkRequest("b@example.com", "1.1.1.1");
        assertThatThrownBy(() -> l.checkRequest("c@example.com", "1.1.1.1")).isInstanceOf(ApiException.class);
        l.checkRequest("c@example.com", "9.9.9.9");
    }

    @Test
    void 서비스_전체_24시간_상한을_넘으면_보내지_않는다() {
        MailRateLimiter l = limiter(100, 100, 2);
        assertThat(l.tryDailySlot()).isTrue();
        now = now.plus(Duration.ofHours(12));
        assertThat(l.tryDailySlot()).isTrue();
        assertThat(l.tryDailySlot()).isFalse();
        now = now.plus(Duration.ofHours(12)); // 첫 발송이 24시간 밖으로
        assertThat(l.tryDailySlot()).isTrue();
        assertThat(l.tryDailySlot()).isFalse();
    }
}
