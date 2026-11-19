package com.ddaypen.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.ddaypen.mail.DisabledEmailSender;
import com.ddaypen.mail.EmailSender;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.context.ActiveProfiles;

/** 운영(prod) 프로필로 켜진다: 메일은 보류(꺼짐 발송기, 토큰을 로그에 남기지 않음), 쿠키 Secure, 서비스 AI 끔 */
@SpringBootTest
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
@ActiveProfiles({"test", "prod"})
@ExtendWith(OutputCaptureExtension.class)
class ProdProfileTest {

    @Autowired
    EmailSender mail;

    @Autowired
    org.springframework.test.web.servlet.MockMvc mvc;

    @Autowired
    com.ddaypen.user.UserRepository users;

    @Autowired
    org.springframework.security.crypto.password.PasswordEncoder encoder;

    @Value("${ddaypen.session.secure-cookie}")
    boolean secureCookie;

    @Value("${ddaypen.ai.default.enabled}")
    boolean aiEnabled;

    @Value("${ddaypen.ai.default.monthly-budget-krw}")
    int budget;

    @Test
    void prod로_켜지고_메일은_보내지_않으며_링크를_로그에_남기지_않는다(CapturedOutput output) {
        assertThat(mail).isInstanceOf(DisabledEmailSender.class);
        mail.send("someone@example.com", "[디데이펜] 이메일 인증", "링크 https://x/verify-email?token=SECRET-TOKEN");
        assertThat(output.getAll()).contains("mail disabled").doesNotContain("SECRET-TOKEN").doesNotContain("someone@example.com");
        assertThat(secureCookie).isTrue();
        assertThat(aiEnabled).isFalse();
        assertThat(budget).isZero();
    }

    @Test
    void prod의_로그인_세션_쿠키는_Secure_HttpOnly다() throws Exception {
        users.findByLoginId("produser").ifPresent(users::delete);
        com.ddaypen.user.User u = new com.ddaypen.user.User("produser", "produser@example.com", encoder.encode("secret1234"));
        u.verifyEmail();
        users.save(u);
        String setCookie = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/auth/login")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"produser\",\"password\":\"secret1234\"}"))
                .andReturn().getResponse().getHeader("Set-Cookie");
        assertThat(setCookie).startsWith("SESSION=").contains("Secure").contains("HttpOnly").contains("SameSite=Lax");
    }
}
