package com.ddaypen.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import jakarta.servlet.http.Cookie;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 계정 박스: 닉네임, 계정 삭제. 실제 로그인 세션으로 검증한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccountApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository users;

    @Autowired
    PasswordEncoder encoder;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc.update("delete from users");
    }

    @Test
    void 닉네임을_바꾸면_me와_계정정보에_나오고_없으면_아이디() throws Exception {
        Cookie s = loginAs("alice");
        call(s, get("/api/auth/me")).andExpect(jsonPath("$.nickname").value("alice"));

        call(s, put("/api/account/nickname"), "{\"nickname\":\" 공부하는 앨리스 \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("공부하는 앨리스"));
        call(s, get("/api/auth/me")).andExpect(jsonPath("$.nickname").value("공부하는 앨리스"));
        call(s, get("/api/account"))
                .andExpect(jsonPath("$.loginId").value("alice"))
                .andExpect(jsonPath("$.email").value("alice@example.com"));

        call(s, put("/api/account/nickname"), "{\"nickname\":\"열세글자는너무길어요요요요\"}")
                .andExpect(status().isBadRequest());
        call(s, put("/api/account/nickname"), "{\"nickname\":\"  \"}").andExpect(status().isBadRequest());
    }

    @Test
    void 계정_삭제는_비밀번호가_맞아야_하고_데이터와_세션이_사라지며_남의_계정은_그대로() throws Exception {
        Cookie alice = loginAs("alice");
        Cookie bob = loginAs("bob");
        String subject = "{\"name\":\"자료구조\",\"examFormat\":\"MIXED\",\"difficulty\":3,\"studyAmount\":3,"
                + "\"exam\":{\"date\":\"" + LocalDate.now().plusDays(5) + "\",\"weight\":\"NORMAL\"}}";
        call(alice, post("/api/subjects"), subject).andExpect(status().isCreated());
        call(bob, post("/api/subjects"), subject).andExpect(status().isCreated());

        call(alice, delete("/api/account"), "{\"password\":\"wrongpass\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("WRONG_PASSWORD"));
        assertThat(users.findByLoginId("alice")).isPresent();

        call(alice, delete("/api/account"), "{\"password\":\"secret123\"}").andExpect(status().isNoContent());

        assertThat(users.findByLoginId("alice")).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from subjects", Integer.class)).isEqualTo(1); // bob 것만
        assertThat(jdbc.queryForObject("select count(*) from exams", Integer.class)).isEqualTo(1);
        call(alice, get("/api/auth/me")).andExpect(status().isUnauthorized()); // 로그아웃됨
        call(bob, get("/api/auth/me")).andExpect(jsonPath("$.loginId").value("bob"));
    }

    @Test
    void 계정을_지우면_다른_기기에_남은_로그인도_끊긴다() throws Exception {
        Cookie phone = loginAs("carol");
        Cookie laptop = login("carol"); // 같은 계정, 다른 기기
        call(phone, delete("/api/account"), "{\"password\":\"secret123\"}").andExpect(status().isNoContent());

        // 지운 계정의 세션으로 요청이 들어와 500·엉뚱한 409가 나던 일(점검 2026-11-19)
        call(laptop, get("/api/account")).andExpect(status().isUnauthorized());
        call(laptop, get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void 로그인하지_않으면_401() throws Exception {
        mvc.perform(get("/api/account")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/account").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"x\"}")).andExpect(status().isUnauthorized());
    }

    // ---- helpers ----

    /** 인증된 계정을 만들고 실제 로그인 API로 세션을 받는다. */
    private Cookie loginAs(String loginId) throws Exception {
        User u = new User(loginId, loginId + "@example.com", encoder.encode("secret123"));
        u.verifyEmail();
        users.save(u);
        return login(loginId);
    }

    /** 실제 로그인 API로 세션(DB)을 받고, 그 세션 쿠키를 돌려준다 */
    private Cookie login(String loginId) throws Exception {
        return mvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"" + loginId + "\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getCookie("SESSION");
    }

    private ResultActions call(Cookie s, MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(req.cookie(s).with(csrf()));
    }

    private ResultActions call(Cookie s, MockHttpServletRequestBuilder req, String json) throws Exception {
        return mvc.perform(req.cookie(s).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json));
    }
}
