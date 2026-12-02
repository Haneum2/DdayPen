package com.ddaypen.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ddaypen.mail.EmailSender;
import com.ddaypen.user.UserRepository;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 메일 발송 실패·남용 방지. 발송기는 목으로 바꾼다(실제 메일 없음). 가입·인증·만료·재사용은 AuthFlowTest */
@SpringBootTest(properties = {"ddaypen.mail.per-email-per-hour=3", "ddaypen.mail.per-ip-per-hour=5"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class MailDeliveryTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EmailSender emailSender;

    @BeforeEach
    void cleanDb() {
        jdbc.update("delete from auth_tokens");
        jdbc.update("delete from users");
    }

    @Test
    void 발송에_실패해도_가입은_성공하고_재발송으로_인증할_수_있다(CapturedOutput output) throws Exception {
        doThrow(new EmailSender.SendFailed("status=401")).when(emailSender).send(anyString(), anyString(), anyString());

        post("/api/auth/signup", "{\"loginId\":\"mailfail1\",\"password\":\"secret1234\",\"email\":\"mf1@example.com\"}", "10.0.0.1")
                .andExpect(status().isCreated());
        assertThat(users.findByLoginId("mailfail1")).isPresent();
        assertThat(output.getAll()).contains("mail send failed (type=EMAIL_VERIFY, reason=status=401)")
                .doesNotContain("mf1@example.com").doesNotContain("token=");

        // 발송기가 다시 동작하고 60초가 지나면 재발송 → 받은 링크로 인증
        doNothing().when(emailSender).send(anyString(), anyString(), anyString());
        jdbc.update("update auth_tokens set created_at = created_at - interval '2' minute");
        post("/api/auth/resend-verification", "{\"email\":\"mf1@example.com\"}", "10.0.0.1").andExpect(status().isOk());
        post("/api/auth/verify-email", "{\"token\":\"" + lastToken("mf1@example.com") + "\"}", "10.0.0.1")
                .andExpect(status().isOk());
        assertThat(users.findByLoginId("mailfail1").orElseThrow().isEmailVerified()).isTrue();
    }

    @Test
    void 비밀번호_재설정_메일_발송이_실패해도_같은_응답이다(CapturedOutput output) throws Exception {
        post("/api/auth/signup", "{\"loginId\":\"mailfail2\",\"password\":\"secret1234\",\"email\":\"mf2@example.com\"}", "10.0.0.2");
        doThrow(new RuntimeException("boom mf2@example.com")).when(emailSender).send(anyString(), anyString(), anyString());
        post("/api/auth/password-reset/request", "{\"email\":\"mf2@example.com\"}", "10.0.0.2").andExpect(status().isOk());
        assertThat(output.getAll()).contains("mail send failed (type=PASSWORD_RESET, reason=RuntimeException)")
                .doesNotContain("boom");
    }

    @Test
    void 같은_이메일로_시간당_3번을_넘으면_429() throws Exception {
        for (int i = 0; i < 3; i++) {
            post("/api/auth/resend-verification", "{\"email\":\"Lim@example.com\"}", "10.0.1." + i).andExpect(status().isOk());
        }
        post("/api/auth/resend-verification", "{\"email\":\"lim@example.com\"}", "10.0.1.9")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("MAIL_RATE_LIMITED"));
        // 재설정 요청도 같은 한도를 쓴다
        post("/api/auth/password-reset/request", "{\"email\":\"lim@example.com\"}", "10.0.1.8")
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void 같은_IP에서_시간당_5번을_넘으면_429이고_가입도_포함된다() throws Exception {
        for (int i = 0; i < 4; i++) {
            post("/api/auth/resend-verification", "{\"email\":\"ip" + i + "@example.com\"}", "10.0.2.1").andExpect(status().isOk());
        }
        post("/api/auth/signup", "{\"loginId\":\"iplimit1\",\"password\":\"secret1234\",\"email\":\"ip9@example.com\"}", "10.0.2.1")
                .andExpect(status().isCreated());
        post("/api/auth/signup", "{\"loginId\":\"iplimit2\",\"password\":\"secret1234\",\"email\":\"ip8@example.com\"}", "10.0.2.1")
                .andExpect(status().isTooManyRequests());
        assertThat(users.findByLoginId("iplimit2")).isEmpty();
    }

    private ResultActions post(String url, String json, String ip) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url)
                .with(csrf()).with(r -> { r.setRemoteAddr(ip); return r; })
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String lastToken(String to) {
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(emailSender, atLeastOnce()).send(eq(to), anyString(), body.capture());
        Matcher m = Pattern.compile("/verify-email[?]token=([A-Za-z0-9_-]+)").matcher(body.getValue());
        assertThat(m.find()).isTrue();
        return m.group(1);
    }
}
