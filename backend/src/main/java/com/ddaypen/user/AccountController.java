package com.ddaypen.user;

import com.ddaypen.auth.AuthController.AuthUser;
import com.ddaypen.common.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 설정의 계정 박스: 아이디·이메일 조회, 닉네임, 계정 삭제. 항상 로그인한 본인 계정만 다룬다. */
@RestController
@RequestMapping("/api/account")
public class AccountController {

    record AccountResponse(String loginId, String email, String nickname) {
        static AccountResponse of(User u) {
            return new AccountResponse(u.getLoginId(), u.getEmail(), u.getDisplayName());
        }
    }

    record NicknameRequest(
            @NotBlank(message = "닉네임을 입력해 주세요.") @Size(max = 12, message = "닉네임은 12자까지 쓸 수 있어요.") String nickname) {
    }

    record DeleteRequest(@NotBlank(message = "비밀번호를 입력해 주세요.") String password) {
    }

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final com.ddaypen.auth.UserSessions sessions;

    public AccountController(UserRepository users, PasswordEncoder passwordEncoder,
            com.ddaypen.auth.UserSessions sessions) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.sessions = sessions;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public AccountResponse get(@AuthenticationPrincipal AuthUser me) {
        return AccountResponse.of(users.findById(me.id()).orElseThrow());
    }

    @PutMapping("/nickname")
    @Transactional
    public AccountResponse changeNickname(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody NicknameRequest req) {
        User user = users.findById(me.id()).orElseThrow();
        user.changeNickname(req.nickname().trim());
        return AccountResponse.of(user);
    }

    /** 비밀번호를 다시 확인하고 계정과 모든 데이터(과목·시험·토큰, DB cascade)를 지운 뒤 로그아웃한다. 되돌릴 수 없다. */
    @DeleteMapping
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody DeleteRequest req,
            HttpServletRequest request) {
        User user = users.findById(me.id()).orElseThrow();
        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "WRONG_PASSWORD", "비밀번호가 맞지 않아요.");
        }
        users.delete(user);
        sessions.logoutAll(user.getLoginId()); // 다른 기기에 남은 로그인도 끊는다(지운 계정으로 요청이 들어오지 않게)
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
    }
}
