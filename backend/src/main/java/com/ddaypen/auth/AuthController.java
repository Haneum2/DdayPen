package com.ddaypen.auth;

import com.ddaypen.mail.MailRateLimiter;
import com.ddaypen.user.User;
import com.ddaypen.user.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.io.Serializable;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    /** 세션에 저장되는 로그인 사용자 */
    /** 세션에 담는 로그인 사용자. getName()이 아이디라 세션 저장소가 사용자별로 세션을 찾는다(모든 기기 로그아웃) */
    public record AuthUser(Long id, String loginId) implements Serializable, java.security.Principal {

        @Override
        public String getName() {
            return loginId;
        }
    }

    record SignupRequest(
            @NotBlank(message = "아이디를 입력해 주세요.") String loginId,
            @NotBlank(message = "비밀번호를 입력해 주세요.")
            @Pattern(regexp = AuthService.PASSWORD_PATTERN, message = AuthService.PASSWORD_RULE) String password,
            @NotBlank(message = "이메일을 입력해 주세요.")
            @Email(message = "이메일 형식이 아니에요.") @Size(max = 254) String email) {
    }

    record LoginRequest(@NotBlank String loginId, @NotBlank String password) {
    }

    record EmailRequest(@NotBlank @Email String email) {
    }

    record TokenRequest(@NotBlank String token) {
    }

    record ResetPasswordRequest(
            @NotBlank String token,
            @NotBlank(message = "새 비밀번호를 입력해 주세요.")
            @Pattern(regexp = AuthService.PASSWORD_PATTERN, message = AuthService.PASSWORD_RULE) String newPassword) {
    }

    /** emailVerified: 가입 직후 바로 로그인할 수 있는지(시연용 인증 생략이 켜져 있으면 true) */
    record UserResponse(String loginId, String email, boolean emailVerified) {
        static UserResponse of(User user) {
            return new UserResponse(user.getLoginId(), user.getEmail(), user.isEmailVerified());
        }
    }

    private final AuthService authService;
    private final SecurityContextRepository securityContextRepository;
    private final UserRepository users;
    private final MailRateLimiter mailLimiter;

    public AuthController(AuthService authService, SecurityContextRepository securityContextRepository,
            UserRepository users, MailRateLimiter mailLimiter) {
        this.mailLimiter = mailLimiter;
        this.authService = authService;
        this.securityContextRepository = securityContextRepository;
        this.users = users;
    }

    /** SPA가 처음 한 번 불러 XSRF-TOKEN 쿠키를 받는다. */
    @GetMapping("/csrf")
    public CsrfToken csrf(CsrfToken token) {
        return token;
    }

    @GetMapping("/check-id")
    public AuthService.IdCheck checkId(@RequestParam String loginId) {
        return authService.checkLoginId(loginId);
    }

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse signup(@Valid @RequestBody SignupRequest req, HttpServletRequest request) {
        mailLimiter.checkRequest(req.email(), request.getRemoteAddr());
        return UserResponse.of(authService.signup(req.loginId(), req.password(), req.email()));
    }

    @PostMapping("/verify-email")
    public void verifyEmail(@Valid @RequestBody TokenRequest req) {
        authService.verifyEmail(req.token());
    }

    @PostMapping("/resend-verification")
    public void resendVerification(@Valid @RequestBody EmailRequest req, HttpServletRequest request) {
        mailLimiter.checkRequest(req.email(), request.getRemoteAddr());
        authService.resendVerification(req.email());
    }

    @PostMapping("/login")
    public UserResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest request,
            HttpServletResponse response) {
        User user = authService.login(req.loginId(), req.password());

        // 세션 고정 공격 방지: 기존 세션이 있으면 ID를 바꾼다.
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(user.getId(), user.getLoginId()), null, List.of()));
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
        return UserResponse.of(user);
    }

    record MeResponse(Long id, String loginId, String nickname) {
    }

    /** 닉네임은 바뀔 수 있어 세션 값이 아니라 DB에서 읽는다. nickname은 없으면 아이디. */
    @GetMapping("/me")
    public MeResponse me(@AuthenticationPrincipal AuthUser user) {
        // 다른 기기에서 계정을 지웠는데 이 세션이 남아 있는 경우
        User u = users.findById(user.id()).orElseThrow(() -> new com.ddaypen.common.ApiException(
                org.springframework.http.HttpStatus.UNAUTHORIZED, "NO_ACCOUNT", "로그인이 필요해요."));
        return new MeResponse(u.getId(), u.getLoginId(), u.getDisplayName());
    }

    @PostMapping("/password-reset/request")
    public void requestPasswordReset(@Valid @RequestBody EmailRequest req, HttpServletRequest request) {
        mailLimiter.checkRequest(req.email(), request.getRemoteAddr());
        authService.requestPasswordReset(req.email());
    }

    @PostMapping("/password-reset/confirm")
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest req) {
        authService.resetPassword(req.token(), req.newPassword());
    }
}
