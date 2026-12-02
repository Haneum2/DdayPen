package com.ddaypen.mail;

import com.ddaypen.common.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * 메일 남용 방지. 요청(가입·인증 재발송·재설정 요청)은 이메일당·IP당 1시간 횟수로, 실제 발송은 서비스 전체 최근 24시간 상한으로 막는다.
 * 요청 수는 가입 여부와 상관없이 세므로 429가 가입 여부를 드러내지 않는다.
 * ponytail: 서버 한 대 기준 메모리 값·전체 잠금(요청이 적음). 여러 대면 공유 저장소로
 */
@Component
public class MailRateLimiter {

    private static final Duration HOUR = Duration.ofHours(1);
    private static final Duration DAY = Duration.ofHours(24);

    private final MailProperties props;
    private final Clock clock;
    private final Map<String, Deque<Instant>> byEmail = new HashMap<>();
    private final Map<String, Deque<Instant>> byIp = new HashMap<>();
    private final Deque<Instant> sent = new ArrayDeque<>();

    public MailRateLimiter(MailProperties props, Clock clock) {
        this.props = props;
        this.clock = clock;
    }

    /** 넘으면 429 MAIL_RATE_LIMITED. 통과하면 이 요청을 센다 */
    public synchronized void checkRequest(String email, String ip) {
        Instant now = clock.instant();
        prune(byEmail, now);
        prune(byIp, now);
        Deque<Instant> e = byEmail.computeIfAbsent(email == null ? "" : email.trim().toLowerCase(java.util.Locale.ROOT), k -> new ArrayDeque<>());
        Deque<Instant> i = byIp.computeIfAbsent(ip == null ? "" : ip, k -> new ArrayDeque<>());
        if (e.size() >= props.perEmailPerHour() || i.size() >= props.perIpPerHour()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "MAIL_RATE_LIMITED",
                    "메일 요청이 너무 잦아요. 1시간쯤 뒤에 다시 시도해 주세요.");
        }
        e.addLast(now);
        i.addLast(now);
    }

    /** 보내도 되면 true(한 통으로 센다). 최근 24시간 상한을 넘으면 false */
    public synchronized boolean tryDailySlot() {
        Instant now = clock.instant();
        while (!sent.isEmpty() && !sent.peekFirst().isAfter(now.minus(DAY))) {
            sent.pollFirst();
        }
        if (sent.size() >= props.dailyLimit()) {
            return false;
        }
        sent.addLast(now);
        return true;
    }

    private static void prune(Map<String, Deque<Instant>> map, Instant now) {
        Instant cutoff = now.minus(HOUR);
        map.values().removeIf(q -> {
            while (!q.isEmpty() && !q.peekFirst().isAfter(cutoff)) {
                q.pollFirst();
            }
            return q.isEmpty();
        });
    }
}
