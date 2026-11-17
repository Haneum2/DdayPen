package com.ddaypen.user;

import com.ddaypen.auth.AuthController.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 학습자 프로필(F1): 학습자 유형, 요일별 공부 가능 시간(분). 항상 로그인한 본인 것만 다룬다. */
@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private static final String MINUTES_RULE = "공부 가능 시간은 하루 0~24시간 사이로 입력해 주세요.";

    /** 요일별 공부 가능 시간(분). null = 아직 설정 안 함(일정 계산에선 0으로 본다). */
    public record StudyMinutes(
            @Min(value = 0, message = MINUTES_RULE) @Max(value = 1440, message = MINUTES_RULE) Integer mon,
            @Min(value = 0, message = MINUTES_RULE) @Max(value = 1440, message = MINUTES_RULE) Integer tue,
            @Min(value = 0, message = MINUTES_RULE) @Max(value = 1440, message = MINUTES_RULE) Integer wed,
            @Min(value = 0, message = MINUTES_RULE) @Max(value = 1440, message = MINUTES_RULE) Integer thu,
            @Min(value = 0, message = MINUTES_RULE) @Max(value = 1440, message = MINUTES_RULE) Integer fri,
            @Min(value = 0, message = MINUTES_RULE) @Max(value = 1440, message = MINUTES_RULE) Integer sat,
            @Min(value = 0, message = MINUTES_RULE) @Max(value = 1440, message = MINUTES_RULE) Integer sun) {
    }

    public record Profile(@NotNull(message = "학습자 유형을 골라 주세요.") LearnerType learnerType,
            @NotNull @Valid StudyMinutes studyMinutes) {

        static Profile of(User u) {
            return new Profile(u.getLearnerType(), u.getStudyMinutes());
        }
    }

    private final UserRepository users;

    public ProfileController(UserRepository users) {
        this.users = users;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public Profile get(@AuthenticationPrincipal AuthUser me) {
        return Profile.of(users.findById(me.id()).orElseThrow());
    }

    @PutMapping
    @Transactional
    public Profile update(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody Profile req) {
        User user = users.findById(me.id()).orElseThrow();
        user.updateProfile(req.learnerType(), req.studyMinutes());
        return Profile.of(user);
    }
}
