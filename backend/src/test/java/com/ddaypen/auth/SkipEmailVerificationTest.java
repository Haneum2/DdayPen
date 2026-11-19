package com.ddaypen.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ddaypen.mail.EmailSender;
import com.ddaypen.user.User;
import com.ddaypen.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 시연 기간 이메일 인증 생략(ddaypen.auth.skip-email-verification). 켜면 가입 즉시 로그인, 끄면 지금처럼 인증 필요 */
class SkipEmailVerificationTest {

    abstract static class Base {

        @Autowired
        MockMvc mvc;

        @Autowired
        UserRepository users;

        @Autowired
        PasswordEncoder encoder;

        @Autowired
        JdbcTemplate jdbc;

        @MockitoBean
        EmailSender emailSender;

        @BeforeEach
        void clean() {
            jdbc.update("delete from users");
        }

        ResultActions signup(String loginId) throws Exception {
            return post("/api/auth/signup", "{\"loginId\":\"" + loginId + "\",\"password\":\"secret1234\",\"email\":\""
                    + loginId + "@example.com\"}");
        }

        ResultActions login(String loginId) throws Exception {
            return post("/api/auth/login", "{\"loginId\":\"" + loginId + "\",\"password\":\"secret1234\"}");
        }

        ResultActions post(String url, String json) throws Exception {
            return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(json));
        }
    }

    @Nested
    @SpringBootTest(properties = "ddaypen.auth.skip-email-verification=true")
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    class 켜면 extends Base {

        @Test
        void 가입하면_메일_없이_바로_로그인할_수_있다() throws Exception {
            signup("demo1").andExpect(status().isCreated()).andExpect(jsonPath("$.emailVerified").value(true));
            login("demo1").andExpect(status().isOk());
            verify(emailSender, never()).send(anyString(), anyString(), anyString());
        }

        @Test
        void 켜기_전에_가입해_인증을_못_한_계정도_로그인하며_인증된다() throws Exception {
            users.save(new User("waiting", "waiting@example.com", encoder.encode("secret1234"))); // 미인증
            login("waiting").andExpect(status().isOk());
            assertThat(users.findByLoginId("waiting").orElseThrow().isEmailVerified()).isTrue();
        }

        @Test
        void 비밀번호가_틀리면_인증되지_않는다() throws Exception {
            users.save(new User("waiting2", "waiting2@example.com", encoder.encode("secret1234")));
            post("/api/auth/login", "{\"loginId\":\"waiting2\",\"password\":\"wrongpass1\"}").andExpect(status().isUnauthorized());
            assertThat(users.findByLoginId("waiting2").orElseThrow().isEmailVerified()).isFalse();
        }
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    class 기본값_꺼짐 extends Base {

        @Test
        void 가입하면_인증_메일을_보내고_인증_전에는_로그인할_수_없다() throws Exception {
            signup("normal1").andExpect(status().isCreated()).andExpect(jsonPath("$.emailVerified").value(false));
            verify(emailSender).send(org.mockito.ArgumentMatchers.eq("normal1@example.com"), anyString(), anyString());
            login("normal1").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));
        }
    }
}
