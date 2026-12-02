package com.ddaypen.auth;

import com.ddaypen.common.ApiException;
import com.ddaypen.mail.EmailSender;
import com.ddaypen.mail.MailRateLimiter;
import com.ddaypen.user.User;
import com.ddaypen.user.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    static final String LOGIN_ID_PATTERN = "^[a-z][a-z0-9]{3,19}$";
    static final String LOGIN_ID_RULE = "아이디는 영문 소문자로 시작하고 영문 소문자·숫자만 써서 4~20자로 만들어 주세요.";
    // 8~64자, 공백·한글 없이 ASCII 출력 문자만(한영 자판 혼동 방지). BCrypt는 72바이트까지만 쓰므로 64자 상한이 그대로 유효하다.
    static final String PASSWORD_PATTERN = "^[\\x21-\\x7E]{8,64}$";
    static final String PASSWORD_RULE = "비밀번호는 8~64자로 만들어 주세요. (공백·한글 불가)";

    /** 같은 사용자에게 메일을 다시 보내기까지 기다리는 시간 */
    static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository users;
    private final AuthTokenRepository tokens;
    private final PasswordEncoder passwordEncoder;
    private final EmailSender emailSender;
    private final MailRateLimiter mailLimiter;
    private final String appBaseUrl;
    private final UserSessions sessions;
    /** 시연 기간에만: 가입하면 바로 인증된 계정(메일 없음). 메일 발송이 보류인 배포에서 쓴다. 시연이 끝나면 끈다 */
    private final boolean skipEmailVerification;

    public AuthService(UserRepository users, AuthTokenRepository tokens, PasswordEncoder passwordEncoder,
            EmailSender emailSender, MailRateLimiter mailLimiter, @Value("${ddaypen.app-base-url}") String appBaseUrl, UserSessions sessions,
            @Value("${ddaypen.auth.skip-email-verification:false}") boolean skipEmailVerification) {
        this.sessions = sessions;
        this.skipEmailVerification = skipEmailVerification;
        if (skipEmailVerification) {
            log.warn(
                    "email verification is SKIPPED (demo only): turn off ddaypen.auth.skip-email-verification after the demo");
        }
        this.users = users;
        this.tokens = tokens;
        this.passwordEncoder = passwordEncoder;
        this.emailSender = emailSender;
        this.mailLimiter = mailLimiter;
        this.appBaseUrl = appBaseUrl;
    }

    public record IdCheck(boolean available, String reason) {
    }

    @Transactional(readOnly = true)
    public IdCheck checkLoginId(String rawLoginId) {
        String loginId = normalize(rawLoginId);
        if (!loginId.matches(LOGIN_ID_PATTERN)) {
            return new IdCheck(false, LOGIN_ID_RULE);
        }
        if (users.existsByLoginId(loginId)) {
            return new IdCheck(false, "이미 사용 중인 아이디예요.");
        }
        return new IdCheck(true, null);
    }

    @Transactional
    public User signup(String rawLoginId, String password, String rawEmail) {
        String loginId = normalize(rawLoginId);
        String email = normalize(rawEmail);
        if (!loginId.matches(LOGIN_ID_PATTERN)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INPUT", LOGIN_ID_RULE);
        }
        if (users.existsByLoginId(loginId)) {
            throw new ApiException(HttpStatus.CONFLICT, "LOGIN_ID_TAKEN", "이미 사용 중인 아이디예요.");
        }
        if (users.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_TAKEN", "이미 가입된 이메일이에요. 로그인하거나 비밀번호를 재설정해 주세요.");
        }
        User user = new User(loginId, email, passwordEncoder.encode(password));
        if (skipEmailVerification) { // 시연용: 메일 없이 바로 정식 계정
            user.verifyEmail();
            return users.save(user);
        }
        user = users.save(user);
        sendVerificationMail(user, Instant.now());
        return user;
    }

    /** 가입 여부를 드러내지 않도록 결과와 상관없이 조용히 끝난다. */
    @Transactional
    public void resendVerification(String rawEmail) {
        users.findByEmail(normalize(rawEmail))
                .filter(user -> !user.isEmailVerified())
                .filter(user -> cooledDown(user, AuthToken.Type.EMAIL_VERIFY))
                .ifPresent(user -> sendVerificationMail(user, Instant.now()));
    }

    @Transactional
    public void verifyEmail(String rawToken) {
        AuthToken token = consume(rawToken, AuthToken.Type.EMAIL_VERIFY);
        token.getUser().verifyEmail();
    }

    @Transactional(noRollbackFor = ApiException.class) // 실패 횟수는 401을 던져도 저장돼야 한다
    public User login(String rawLoginId, String password) {
        Instant now = Instant.now();
        User user = users.findByLoginId(normalize(rawLoginId))
                .orElseThrow(AuthService::badCredentials);
        if (user.isLocked(now)) {
            throw new ApiException(HttpStatus.LOCKED, "ACCOUNT_LOCKED",
                    "로그인에 여러 번 실패해 잠시 잠겼어요. 잠금이 풀린 뒤 다시 시도하거나 비밀번호를 재설정해 주세요.",
                    Map.of("lockedUntil", user.getLockedUntil().toString()));
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            user.recordFailedLogin(now);
            throw badCredentials();
        }
        user.resetLoginFailures();
        if (!user.isEmailVerified() && skipEmailVerification) {
            user.verifyEmail(); // 시연용: 스위치를 켜기 전에 가입해 인증을 못 한 계정도 로그인하며 인증 처리
        }
        // 비밀번호가 맞을 때만 인증 여부를 알려 준다(이메일도 이때만 돌려준다).
        if (!user.isEmailVerified()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "EMAIL_NOT_VERIFIED",
                    "이메일 인증을 마쳐야 로그인할 수 있어요. 메일함을 확인해 주세요.",
                    Map.of("email", user.getEmail()));
        }
        return user;
    }

    /** 가입 여부를 드러내지 않도록 결과와 상관없이 조용히 끝난다. */
    @Transactional
    public void requestPasswordReset(String rawEmail) {
        users.findByEmail(normalize(rawEmail))
                .filter(user -> cooledDown(user, AuthToken.Type.PASSWORD_RESET))
                .ifPresent(user -> {
                    String token = issueToken(user, AuthToken.Type.PASSWORD_RESET, Instant.now());
                    deliver(AuthToken.Type.PASSWORD_RESET, user.getEmail(), "[디데이펜] 비밀번호 재설정",
                            "아래 링크에서 새 비밀번호를 설정해 주세요. 링크는 30분 동안 한 번만 쓸 수 있어요.\n"
                                    + appBaseUrl + "/password-reset/confirm?token=" + token);
                });
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        User user = consume(rawToken, AuthToken.Type.PASSWORD_RESET).getUser();
        user.changePassword(passwordEncoder.encode(newPassword));
        user.verifyEmail(); // 메일 링크를 열었으니 이메일 소유가 확인된 것
        tokens.deleteUnused(user, AuthToken.Type.PASSWORD_RESET);
        sessions.logoutAll(user.getLoginId()); // 탈취된 세션이 있어도 재설정하면 모든 기기에서 끊긴다
    }

    private void sendVerificationMail(User user, Instant now) {
        String token = issueToken(user, AuthToken.Type.EMAIL_VERIFY, now);
        deliver(AuthToken.Type.EMAIL_VERIFY, user.getEmail(), "[디데이펜] 이메일 인증",
                user.getLoginId() + "님, 아래 링크를 눌러 이메일 인증을 마쳐 주세요. 링크는 24시간 동안 한 번만 쓸 수 있어요.\n"
                        + "가입하고 15일 안에 인증하지 않으면 계정이 자동으로 지워져요.\n"
                        + appBaseUrl + "/verify-email?token=" + token);
    }

    /**
     * 메일을 보낸다. 실패하거나 하루 상한이면 WARN만 남기고 넘어간다(가입·요청은 성공, 토큰은 남아 재발송으로 복구).
     * 로그에는 종류와 실패 이유(상태 코드 등)만: 키·받는 주소·링크는 남기지 않는다.
     */
    private void deliver(AuthToken.Type type, String to, String subject, String body) {
        if (!mailLimiter.tryDailySlot()) {
            log.warn("mail daily limit reached: not sent (type={})", type);
            return;
        }
        try {
            emailSender.send(to, subject, body);
        } catch (EmailSender.SendFailed e) {
            log.warn("mail send failed (type={}, reason={})", type, e.getMessage());
        } catch (RuntimeException e) {
            log.warn("mail send failed (type={}, reason={})", type, e.getClass().getSimpleName());
        }
    }

    /** 이전 미사용 토큰을 지우고 새 토큰을 발급해 원문을 돌려준다(원문은 메일로만 나간다). */
    private String issueToken(User user, AuthToken.Type type, Instant now) {
        tokens.deleteUnused(user, type);
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tokens.save(new AuthToken(user, type, sha256(raw), now));
        return raw;
    }

    private AuthToken consume(String rawToken, AuthToken.Type type) {
        Instant now = Instant.now();
        AuthToken token = tokens.findByTokenHashAndType(sha256(rawToken == null ? "" : rawToken), type)
                .filter(t -> !t.isUsed())
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "TOKEN_INVALID",
                        "유효하지 않거나 이미 사용한 링크예요."));
        if (token.isExpired(now)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TOKEN_EXPIRED", "링크 유효시간이 지났어요. 메일을 다시 받아 주세요.");
        }
        token.markUsed(now);
        return token;
    }

    private boolean cooledDown(User user, AuthToken.Type type) {
        return tokens.findFirstByUserAndTypeOrderByCreatedAtDesc(user, type)
                .map(t -> t.getCreatedAt().plus(RESEND_COOLDOWN).isBefore(Instant.now()))
                .orElse(true);
    }

    private static ApiException badCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "BAD_CREDENTIALS", "아이디 또는 비밀번호가 맞지 않아요.");
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    static String sha256(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
