package com.ddaypen.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ddaypen.mail.EmailSender;
import com.ddaypen.user.User;
import com.ddaypen.user.UserRepository;
import java.util.regex.Matcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import jakarta.servlet.http.Cookie;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthFlowTest {

    private static final String PASSWORD = "secret1234";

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
    void 가입_인증_로그인_전체_흐름() throws Exception {
        signup("student1", PASSWORD, "Student1@Example.com").andExpect(status().isCreated());

        // 인증 전에는 비밀번호가 맞아도 로그인할 수 없고, 인증 안내를 받는다
        login("student1", PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"))
                .andExpect(jsonPath("$.email").value("student1@example.com"));

        // 메일로 받은 링크의 토큰으로 인증
        String token = lastMailToken("student1@example.com", "/verify-email?token=");
        postJson("/api/auth/verify-email", "{\"token\":\"" + token + "\"}").andExpect(status().isOk());
        assertThat(users.findByLoginId("student1").orElseThrow().isEmailVerified()).isTrue();

        // 같은 링크는 두 번 쓸 수 없다
        postJson("/api/auth/verify-email", "{\"token\":\"" + token + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));

        // 로그인 → 세션으로 /me 조회 → 로그아웃
        Cookie session = login("student1", PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loginId").value("student1"))
                .andReturn().getResponse().getCookie("SESSION");
        mvc.perform(get("/api/auth/me").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loginId").value("student1"));
        mvc.perform(post("/api/auth/logout").cookie(session).with(csrf())).andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").cookie(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void 로그인_세션은_DB에_14일_저장되고_쿠키는_HttpOnly로_브라우저를_닫아도_남는다() throws Exception {
        createVerifiedUser("student10", "s10@example.com");
        var res = login("student10", PASSWORD).andExpect(status().isOk()).andReturn().getResponse();
        assertThat(res.getHeader("Set-Cookie")).contains("HttpOnly").contains("SameSite=Lax");
        Cookie session = res.getCookie("SESSION");

        assertThat(session.isHttpOnly()).isTrue();
        assertThat(session.getMaxAge()).isEqualTo(14 * 24 * 3600);
        // 서버 메모리가 아니라 DB에 있어 서버를 다시 켜도 로그인이 유지된다. 사용자 이름(아이디)으로 찾을 수 있다
        assertThat(jdbc.queryForObject("select max_inactive_interval from spring_session where principal_name = ?",
                Integer.class, "student10")).isEqualTo(14 * 24 * 3600);
    }

    @Test
    void 비밀번호를_재설정하면_모든_기기의_로그인이_끊긴다() throws Exception {
        createVerifiedUser("student11", "s11@example.com");
        Cookie phone = login("student11", PASSWORD).andReturn().getResponse().getCookie("SESSION");
        Cookie laptop = login("student11", PASSWORD).andReturn().getResponse().getCookie("SESSION");
        mvc.perform(get("/api/auth/me").cookie(phone)).andExpect(status().isOk());

        postJson("/api/auth/password-reset/request", "{\"email\":\"s11@example.com\"}").andExpect(status().isOk());
        String token = lastMailToken("s11@example.com", "/password-reset/confirm?token=");
        postJson("/api/auth/password-reset/confirm", "{\"token\":\"" + token + "\",\"newPassword\":\"newpass5678\"}")
                .andExpect(status().isOk());

        mvc.perform(get("/api/auth/me").cookie(phone)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").cookie(laptop)).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("select count(*) from spring_session where principal_name = ?", Integer.class,
                "student11")).isZero();
    }

    @Test
    void 비밀번호는_BCrypt_해시로만_저장된다() throws Exception {
        signup("student2", PASSWORD, "s2@example.com").andExpect(status().isCreated());

        String stored = users.findByLoginId("student2").orElseThrow().getPasswordHash();
        assertThat(stored).startsWith("{bcrypt}$2").doesNotContain(PASSWORD);
        // DB 어느 컬럼에도 원문이 없다
        Integer plainCount = jdbc.queryForObject(
                "select count(*) from users where password_hash = ? or login_id = ? or email = ?",
                Integer.class, PASSWORD, PASSWORD, PASSWORD);
        assertThat(plainCount).isZero();
    }

    @Test
    void 아이디_규칙과_중복확인() throws Exception {
        mvc.perform(get("/api/auth/check-id").param("loginId", "1abc"))
                .andExpect(jsonPath("$.available").value(false));
        mvc.perform(get("/api/auth/check-id").param("loginId", "abc")) // 3자
                .andExpect(jsonPath("$.available").value(false));
        mvc.perform(get("/api/auth/check-id").param("loginId", "student3"))
                .andExpect(jsonPath("$.available").value(true));

        signup("student3", PASSWORD, "s3@example.com").andExpect(status().isCreated());
        mvc.perform(get("/api/auth/check-id").param("loginId", "Student3")) // 대소문자 무시
                .andExpect(jsonPath("$.available").value(false));
        signup("STUDENT3", PASSWORD, "other@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOGIN_ID_TAKEN"));
        signup("student4", PASSWORD, "S3@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
        signup("student5", "seven77", "s5@example.com") // 7자
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("password"));
        signup("student6", "한글비밀번호입니다", "s6@example.com") // 한글
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("password"));
        signup("student7", "has space", "s7@example.com") // 공백
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("password"));
        signup("student8", "onlyletters", "s8@example.com").andExpect(status().isCreated()); // 영문만 8자 이상 OK
        signup("student9", "12345678", "s9@example.com").andExpect(status().isCreated()); // 숫자만 8자 OK
    }

    @Test
    void 다섯_번_틀리면_잠기고_맞는_비밀번호도_거부된다() throws Exception {
        createVerifiedUser("student6", "s6@example.com");

        for (int i = 0; i < User.MAX_FAILED_LOGINS; i++) {
            login("student6", "wrong1234").andExpect(status().isUnauthorized());
        }
        login("student6", PASSWORD)
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
    }

    @Test
    void 만료된_인증_링크는_거부된다() throws Exception {
        signup("student7", PASSWORD, "s7@example.com").andExpect(status().isCreated());
        String token = lastMailToken("s7@example.com", "/verify-email?token=");
        jdbc.update("update auth_tokens set expires_at = expires_at - interval '25' hour");

        postJson("/api/auth/verify-email", "{\"token\":\"" + token + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));
    }

    @Test
    void 비밀번호_재설정_후_새_비밀번호로_로그인하고_잠금도_풀린다() throws Exception {
        createVerifiedUser("student8", "s8@example.com");
        for (int i = 0; i < User.MAX_FAILED_LOGINS; i++) {
            login("student8", "wrong1234");
        }

        postJson("/api/auth/password-reset/request", "{\"email\":\"s8@example.com\"}").andExpect(status().isOk());
        String token = lastMailToken("s8@example.com", "/password-reset/confirm?token=");
        postJson("/api/auth/password-reset/confirm", "{\"token\":\"" + token + "\",\"newPassword\":\"newpass5678\"}")
                .andExpect(status().isOk());

        login("student8", PASSWORD).andExpect(status().isUnauthorized());
        login("student8", "newpass5678").andExpect(status().isOk());
    }

    @Test
    void 없는_이메일로_요청해도_같은_응답이고_메일은_안_간다() throws Exception {
        postJson("/api/auth/password-reset/request", "{\"email\":\"nobody@example.com\"}").andExpect(status().isOk());
        postJson("/api/auth/resend-verification", "{\"email\":\"nobody@example.com\"}").andExpect(status().isOk());
        verify(emailSender, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    void 인증_메일_재발송은_60초_안에는_다시_보내지_않는다() throws Exception {
        signup("student9", PASSWORD, "s9@example.com").andExpect(status().isCreated());
        clearInvocations(emailSender);

        postJson("/api/auth/resend-verification", "{\"email\":\"s9@example.com\"}").andExpect(status().isOk());
        verify(emailSender, never()).send(anyString(), anyString(), anyString());

        jdbc.update("update auth_tokens set created_at = created_at - interval '2' minute");
        postJson("/api/auth/resend-verification", "{\"email\":\"s9@example.com\"}").andExpect(status().isOk());
        String token = lastMailToken("s9@example.com", "/verify-email?token=");
        postJson("/api/auth/verify-email", "{\"token\":\"" + token + "\"}").andExpect(status().isOk());
    }

    @Test
    void CSRF_토큰이_없으면_상태를_바꾸는_요청은_거부된다() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"a\",\"password\":\"b\"}"))
                .andExpect(status().isForbidden());
    }

    // ---- helpers ----

    private void createVerifiedUser(String loginId, String email) throws Exception {
        signup(loginId, PASSWORD, email).andExpect(status().isCreated());
        String token = lastMailToken(email, "/verify-email?token=");
        postJson("/api/auth/verify-email", "{\"token\":\"" + token + "\"}").andExpect(status().isOk());
    }

    private ResultActions signup(String loginId, String password, String email) throws Exception {
        return postJson("/api/auth/signup",
                "{\"loginId\":\"%s\",\"password\":\"%s\",\"email\":\"%s\"}".formatted(loginId, password, email));
    }

    private ResultActions login(String loginId, String password) throws Exception {
        return postJson("/api/auth/login", "{\"loginId\":\"%s\",\"password\":\"%s\"}".formatted(loginId, password));
    }

    private ResultActions postJson(String url, String json) throws Exception {
        return mvc.perform(post(url).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    /** 가장 최근에 그 주소로 보낸 메일 본문에서 링크 토큰을 꺼낸다. */
    private String lastMailToken(String to, String linkPath) {
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(emailSender, org.mockito.Mockito.atLeastOnce()).send(eq(to), anyString(), body.capture());
        String last = body.getValue();
        assertThat(last).contains("http://localhost:5173" + linkPath);
        Matcher m = java.util.regex.Pattern.compile("token=([A-Za-z0-9_-]+)").matcher(last);
        assertThat(m.find()).isTrue();
        return m.group(1);
    }
}
