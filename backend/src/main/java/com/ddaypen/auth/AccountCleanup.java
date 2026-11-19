package com.ddaypen.auth;

import com.ddaypen.user.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 미인증 계정 자동 삭제(PRD 섹션 5). 매일 새벽 4시(한국 시간), 가입 후 ddaypen.account.unverified-retention-days(15일)가
 * 지나도록 이메일 인증을 마치지 않은 계정과 유효시간이 지난 인증·재설정 토큰을 지운다.
 * ponytail: 서버 한 대 기준. 여러 대가 되면 한 대만 돌도록 잠금(ShedLock 등)을 붙인다
 */
@Component
public class AccountCleanup {

    private static final Logger log = LoggerFactory.getLogger(AccountCleanup.class);

    private final UserRepository users;
    private final AuthTokenRepository tokens;
    private final Clock clock;
    private final Duration retention;

    public AccountCleanup(UserRepository users, AuthTokenRepository tokens, Clock clock,
            @Value("${ddaypen.account.unverified-retention-days:15}") int retentionDays) {
        this.users = users;
        this.tokens = tokens;
        this.clock = clock;
        this.retention = Duration.ofDays(retentionDays);
    }

    @Scheduled(cron = "${ddaypen.account.cleanup-cron:0 0 4 * * *}", zone = "Asia/Seoul")
    @Transactional
    public void run() {
        Instant now = Instant.now(clock);
        int expiredTokens = tokens.deleteExpired(now);
        int accounts = users.deleteUnverifiedCreatedBefore(now.minus(retention));
        // 개수만 남긴다(아이디·이메일은 남기지 않는다)
        log.info("account cleanup: unverified accounts deleted={} expired tokens deleted={}", accounts, expiredTokens);
    }

    @Configuration
    @EnableScheduling
    static class SchedulingConfig {
    }
}
