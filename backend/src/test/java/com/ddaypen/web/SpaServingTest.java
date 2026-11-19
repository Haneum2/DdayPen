package com.ddaypen.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ddaypen.auth.AuthController.AuthUser;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** 한 서버로 서비스: 화면 주소는 index.html, 파일은 그대로, /api는 여전히 로그인 필요(테스트용 static/은 src/test/resources) */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SpaServingTest {

    @Autowired
    MockMvc mvc;

    @Test
    void 화면_주소는_로그인_없이_index_html을_주고_새로고침해도_열린다() throws Exception {
        // "/"는 스프링의 시작 페이지 처리가 index.html로 넘긴다(MockMvc는 넘김을 실행하지 않아 주소만 본다)
        mvc.perform(get("/")).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl("index.html"));
        for (String path : new String[] {"/index.html", "/planner", "/planner/new", "/settings", "/verify-email"}) {
            mvc.perform(get(path)).andExpect(status().isOk())
                    .andExpect(content().string(org.hamcrest.Matchers.containsString("SPA-INDEX")));
        }
        mvc.perform(get("/assets/app.js")).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("asset")));
    }

    @Test
    void api는_화면으로_넘기지_않고_로그인을_요구한다() throws Exception {
        mvc.perform(get("/api/tasks")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/unknown")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/unknown").with(authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(1L, "x"), null, List.of())))).andExpect(status().isNotFound());
        mvc.perform(get("/api/health")).andExpect(status().isOk());
    }
}
