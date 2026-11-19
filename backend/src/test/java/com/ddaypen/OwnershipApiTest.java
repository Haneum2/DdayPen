package com.ddaypen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ddaypen.ai.AiTestSupport;
import com.ddaypen.auth.AuthController.AuthUser;
import com.ddaypen.subject.SubjectService;
import com.ddaypen.user.LearnerType;
import com.ddaypen.user.ProfileController.StudyMinutes;
import com.ddaypen.user.User;
import com.ddaypen.user.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 점검(2026-11-19) 권한 회귀: 다른 사람의 과목·메모·일정·재조정·범위 항목에 손댈 수 없고, 있는지도 드러나지 않는다(404).
 * 기능별 테스트에 흩어진 확인을 한 흐름으로 다시 본다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(AiTestSupport.class)
class OwnershipApiTest {

    static final LocalDate TODAY = LocalDate.now(SubjectService.ZONE);

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 다른_사람의_데이터는_보이지_않고_고칠_수_없으며_없는_것과_같은_404다() throws Exception {
        jdbc.update("delete from users");
        AuthUser alice = save("alice");
        AuthUser bob = save("bob");

        long subject = createSubject(alice, "자료구조");
        long item = ((Number) JsonPath.read(body(call(alice, get("/api/subjects/" + subject))), "$.exam.scopeItems[0].id")).longValue();
        long note = ((Number) JsonPath.read(body(call(alice, post("/api/subjects/" + subject + "/notes"), "{\"content\":\"3장 서술형\"}")), "$.id")).longValue();
        String preview = body(call(alice, post("/api/schedule/preview"), "{}"));
        String tasks = body(call(alice, post("/api/schedule/accept"),
                "{\"previewHash\":\"" + JsonPath.read(preview, "$.previewHash") + "\"}"));
        long task = ((Number) JsonPath.read(tasks, "$[0].id")).longValue();
        long missing = 999_999;

        // 남의 것과 없는 것은 같은 응답(존재 여부를 드러내지 않음)
        for (long id : new long[] {subject, missing}) {
            call(bob, get("/api/subjects/" + id + "/notes")).andExpect(status().isNotFound());
            call(bob, get("/api/subjects/" + id)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("SUBJECT_NOT_FOUND"));
        }
        for (long id : new long[] {note, missing}) {
            call(bob, put("/api/notes/" + id), "{\"content\":\"가로채기\"}").andExpect(status().isNotFound());
            call(bob, delete("/api/notes/" + id)).andExpect(status().isNotFound());
        }
        for (long id : new long[] {task, missing}) {
            call(bob, patch("/api/tasks/" + id), "{\"done\":true}").andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        }

        // 내 과목에 남의 범위 항목 ID를 끼워 넣어도 가져올 수 없다
        long bobSubject = createSubject(bob, "운영체제");
        call(bob, put("/api/subjects/" + bobSubject + "/scope-items"),
                "{\"items\":[{\"id\":" + item + ",\"name\":\"훔친 3장\",\"importance\":\"HIGH\"}]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SCOPE_ITEM_NOT_FOUND"));

        // 목록·일정·재조정 안내에는 내 것만
        call(bob, get("/api/tasks")).andExpect(jsonPath("$.length()").value(0));
        call(bob, get("/api/schedule/status")).andExpect(jsonPath("$.hasTasks").value(false));
        call(bob, get("/api/subjects")).andExpect(jsonPath("$[*].name").value(org.hamcrest.Matchers.contains("운영체제")));
        call(bob, get("/api/ai/status")).andExpect(jsonPath("$.ownKey").doesNotExist());

        // 앨리스 데이터는 그대로
        assertThat(jdbc.queryForObject("select content from important_notes where id = ?", String.class, note)).isEqualTo("3장 서술형");
        assertThat(jdbc.queryForObject("select done from study_tasks where id = ?", Boolean.class, task)).isFalse();
        assertThat(jdbc.queryForObject("select name from scope_items where id = ?", String.class, item)).isEqualTo("3장");
    }

    private long createSubject(AuthUser as, String name) throws Exception {
        String json = """
                {"name":"%s","color":null,"examFormat":"MIXED","difficulty":3,"studyAmount":2,
                 "exam":{"date":"%s","time":null,"scope":null,"weight":"NORMAL","scopeItems":[{"name":"3장","importance":"HIGH"}]}}"""
                .formatted(name, TODAY.plusDays(7));
        return ((Number) JsonPath.read(body(call(as, post("/api/subjects"), json).andExpect(status().isCreated())), "$.id")).longValue();
    }

    private AuthUser save(String loginId) {
        User u = new User(loginId, loginId + "@example.com", "{noop}x");
        u.updateProfile(LearnerType.UNIVERSITY, new StudyMinutes(120, 120, 120, 120, 120, 120, 120));
        u = users.save(u);
        return new AuthUser(u.getId(), loginId);
    }

    private static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private ResultActions call(AuthUser as, MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(req.with(csrf()).with(authentication(UsernamePasswordAuthenticationToken.authenticated(as, null, List.of()))));
    }

    private ResultActions call(AuthUser as, MockHttpServletRequestBuilder req, String json) throws Exception {
        return call(as, req.contentType(MediaType.APPLICATION_JSON).content(json));
    }
}
