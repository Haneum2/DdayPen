package com.ddaypen.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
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
import org.junit.jupiter.api.BeforeEach;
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

/** 범위 항목 API, 일정 미리보기·수락, 항목 체크·고정과 권한 검사 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(AiTestSupport.class) // 실제 AI를 부르지 않게(모의 응답은 형식이 틀려 규칙 문구가 된다)
class ScheduleApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    AuthUser alice;
    AuthUser bob;

    static final LocalDate TODAY = LocalDate.now(SubjectService.ZONE);

    @BeforeEach
    void setUp() {
        jdbc.update("delete from users"); // 과목·시험·범위 항목·일정 항목은 cascade로 함께 지워진다
        alice = save("alice", 240);
        bob = save("bob", 240);
    }

    // ---------- 범위 항목 ----------

    @Test
    void 과목_저장때_범위_항목을_함께_넣고_목록_교체로_추가_수정_삭제_순서변경() throws Exception {
        long id = createSubject(alice, "자료구조", items("3장", "HIGH", "4장", "NORMAL"));
        String body = call(alice, get("/api/subjects/" + id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.exam.scopeItems[0].name").value("3장"))
                .andExpect(jsonPath("$.exam.scopeItems[0].importance").value("HIGH"))
                .andExpect(jsonPath("$.exam.scopeItems[0].volume").value("NORMAL")) // 기본값
                .andExpect(jsonPath("$.exam.scopeItems[0].source").value("MANUAL"))
                .andExpect(jsonPath("$.exam.scopeItems[1].name").value("4장"))
                .andReturn().getResponse().getContentAsString();
        long ch4 = ((Number) JsonPath.read(body, "$.exam.scopeItems[1].id")).longValue();

        // 4장을 앞으로, 이름·분량 수정, 3장 삭제, 5장(AI) 추가
        call(alice, put("/api/subjects/" + id + "/scope-items"), """
                {"items":[{"id":%d,"name":"4장 트리","importance":"UNSURE","volume":"LARGE"},
                          {"name":"5장","importance":"HIGH","source":"AI"}]}""".formatted(ch4))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exam.scopeItems.length()").value(2))
                .andExpect(jsonPath("$.exam.scopeItems[0].id").value(ch4))
                .andExpect(jsonPath("$.exam.scopeItems[0].name").value("4장 트리"))
                .andExpect(jsonPath("$.exam.scopeItems[0].volume").value("LARGE"))
                .andExpect(jsonPath("$.exam.scopeItems[1].name").value("5장"))
                .andExpect(jsonPath("$.exam.scopeItems[1].source").value("AI"));

        // 과목 수정 때 scopeItems를 빼고 보내면 항목은 그대로
        call(alice, put("/api/subjects/" + id), subjectJson("자료구조", null)).andExpect(status().isOk())
                .andExpect(jsonPath("$.exam.scopeItems.length()").value(2));
    }

    @Test
    void 범위_항목_권한과_입력_검증() throws Exception {
        long aliceSubject = createSubject(alice, "자료구조", items("3장", "HIGH"));
        long bobSubject = createSubject(bob, "운영체제", items("1장", "NORMAL"));
        long bobItem = ((Number) JsonPath.read(call(bob, get("/api/subjects/" + bobSubject))
                .andReturn().getResponse().getContentAsString(), "$.exam.scopeItems[0].id")).longValue();

        String one = "{\"items\":[{\"name\":\"가로채기\",\"importance\":\"HIGH\"}]}";
        call(bob, put("/api/subjects/" + aliceSubject + "/scope-items"), one).andExpect(status().isNotFound());
        // 남의 항목 id를 내 과목에 넣을 수 없다
        call(alice, put("/api/subjects/" + aliceSubject + "/scope-items"),
                "{\"items\":[{\"id\":%d,\"name\":\"x\",\"importance\":\"HIGH\"}]}".formatted(bobItem))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SCOPE_ITEM_NOT_FOUND"));
        call(alice, put("/api/subjects/" + aliceSubject + "/scope-items"), "{\"items\":[{\"name\":\" \",\"importance\":\"HIGH\"}]}")
                .andExpect(status().isBadRequest());
        call(alice, put("/api/subjects/" + aliceSubject + "/scope-items"), "{\"items\":[{\"name\":\"1장\"}]}")
                .andExpect(status().isBadRequest());

        long noExam = createSubjectRaw(alice, subjectJson("영어", "null"));
        call(alice, put("/api/subjects/" + noExam + "/scope-items"), one)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("NO_EXAM"));
        // bob의 항목은 그대로
        call(bob, get("/api/subjects/" + bobSubject)).andExpect(jsonPath("$.exam.scopeItems[0].name").value("1장"));
    }

    // ---------- 미리보기·수락 ----------

    @Test
    void 미리보기는_저장하지_않고_수락하면_저장된다() throws Exception {
        createSubject(alice, "자료구조", items("3장", "HIGH", "4장", "NORMAL"));

        String preview = call(alice, post("/api/schedule/preview"), "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.tasks.length()").isNotEmpty())
                .andExpect(jsonPath("$.shortage").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        call(alice, get("/api/tasks")).andExpect(jsonPath("$.length()").value(0));

        String hash = JsonPath.read(preview, "$.previewHash");
        List<Object> previewTasks = JsonPath.read(preview, "$.tasks");
        call(alice, post("/api/schedule/accept"), "{\"previewHash\":\"다른값\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PREVIEW_STALE"));
        call(alice, post("/api/schedule/accept"), "{\"previewHash\":\"%s\"}".formatted(hash))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(previewTasks.size()))
                .andExpect(jsonPath("$[0].title").value(org.hamcrest.Matchers.startsWith("3장 학습")))
                .andExpect(jsonPath("$[0].reasonText").value(org.hamcrest.Matchers.containsString("중요도 높음")))
                .andExpect(jsonPath("$[0].done").value(false));

        call(bob, get("/api/tasks")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void 다시_만들어도_완료와_고정_항목은_남는다() throws Exception {
        createSubject(alice, "자료구조", items("3장", "HIGH", "4장", "NORMAL"));
        String tasks = accept(alice, "{}");
        long first = ((Number) JsonPath.read(tasks, "$[0].id")).longValue();
        long second = ((Number) JsonPath.read(tasks, "$[1].id")).longValue();

        call(alice, patch("/api/tasks/" + first), "{\"done\":true}").andExpect(jsonPath("$.done").value(true));
        call(alice, patch("/api/tasks/" + second), "{\"locked\":true}").andExpect(jsonPath("$.locked").value(true));

        String again = accept(alice, "{}");
        List<Integer> ids = JsonPath.read(again, "$[*].id");
        assertThat(ids.stream().map(Integer::longValue)).contains(first, second);
        // 같은 내용을 두 번 넣지 않는다(추가 복습은 남는 시간에 따라 달라질 수 있어 뺀다)
        String base = "$[?(@.reasonCode != 'EXTRA_REVIEW')].minutes";
        int total = JsonPath.<List<Integer>>read(again, base).stream().mapToInt(Integer::intValue).sum();
        int before = JsonPath.<List<Integer>>read(tasks, base).stream().mapToInt(Integer::intValue).sum();
        assertThat(total).isEqualTo(before);
    }

    @Test
    void 시간이_모자라면_부족분과_후보를_주고_그대로_수락하면_날짜_없는_항목으로_남긴다() throws Exception {
        users.findById(alice.id()).ifPresent(u -> {
            u.updateProfile(LearnerType.UNIVERSITY, new StudyMinutes(0, 0, 0, 0, 0, 0, 0));
            users.save(u);
        });
        createSubject(alice, "자료구조", items("3장", "HIGH"));

        call(alice, post("/api/schedule/preview"), "{}")
                .andExpect(jsonPath("$.shortage.totalMinutes").value(org.hamcrest.Matchers.greaterThan(0)))
                .andExpect(jsonPath("$.shortage.candidates[0].kind").value("REVIEW"));
        String saved = accept(alice, "{}");
        List<Object> dates = JsonPath.read(saved, "$[*].date");
        assertThat(dates).isNotEmpty().allMatch(d -> d == null);
        long unplaced = ((Number) JsonPath.read(saved, "$[0].id")).longValue();
        call(alice, patch("/api/tasks/" + unplaced), "{\"locked\":true}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TASK_NOT_PLACED"));
    }

    @Test
    void 빼기_후보를_빼고_미리보기() throws Exception {
        long id = createSubject(alice, "자료구조", items("3장", "HIGH"));
        long item = ((Number) JsonPath.read(call(alice, get("/api/subjects/" + id))
                .andReturn().getResponse().getContentAsString(), "$.exam.scopeItems[0].id")).longValue();
        String exclude = "{\"exclude\":[{\"subjectId\":%d,\"scopeItemId\":%d,\"kind\":\"REVIEW\"}]}".formatted(id, item);

        String preview = call(alice, post("/api/schedule/preview"), exclude).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(preview, "$.tasks[?(@.reason.code != 'EXTRA_REVIEW')].kind")).doesNotContain("REVIEW");
    }

    // ---------- 항목 권한 ----------

    @Test
    void 남의_일정_항목은_수정할_수_없다() throws Exception {
        createSubject(alice, "자료구조", items("3장", "HIGH"));
        long task = ((Number) JsonPath.read(accept(alice, "{}"), "$[0].id")).longValue();

        call(bob, patch("/api/tasks/" + task), "{\"done\":true}").andExpect(status().isNotFound());
        call(alice, get("/api/tasks")).andExpect(jsonPath("$[0].done").value(false));
    }

    @Test
    void 로그인하지_않으면_401() throws Exception {
        mvc.perform(post("/api/schedule/preview").with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/tasks")).andExpect(status().isUnauthorized());
    }

    // ---------- helpers ----------

    private String accept(AuthUser as, String body) throws Exception {
        String preview = call(as, post("/api/schedule/preview"), body).andReturn().getResponse().getContentAsString();
        String hash = JsonPath.read(preview, "$.previewHash");
        return call(as, post("/api/schedule/accept"), "{\"previewHash\":\"%s\"}".formatted(hash))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private AuthUser save(String loginId, int minutes) {
        User u = new User(loginId, loginId + "@example.com", "{noop}x");
        u.updateProfile(LearnerType.UNIVERSITY, new StudyMinutes(minutes, minutes, minutes, minutes, minutes, minutes, minutes));
        u = users.save(u);
        return new AuthUser(u.getId(), loginId);
    }

    private ResultActions call(AuthUser as, MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(with(as, req));
    }

    private ResultActions call(AuthUser as, MockHttpServletRequestBuilder req, String json) throws Exception {
        return mvc.perform(with(as, req.contentType(MediaType.APPLICATION_JSON).content(json)));
    }

    private MockHttpServletRequestBuilder with(AuthUser user, MockHttpServletRequestBuilder req) {
        return req.with(csrf()).with(authentication(
                UsernamePasswordAuthenticationToken.authenticated(user, null, List.of())));
    }

    /** "3장","HIGH","4장","NORMAL" → scopeItems JSON */
    private static String items(String... pairs) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < pairs.length; i += 2) {
            sb.append(i == 0 ? "" : ",").append("{\"name\":\"%s\",\"importance\":\"%s\"}".formatted(pairs[i], pairs[i + 1]));
        }
        return sb.append("]").toString();
    }

    private long createSubject(AuthUser as, String name, String items) throws Exception {
        return createSubjectRaw(as, subjectJson(name, items));
    }

    private long createSubjectRaw(AuthUser as, String json) throws Exception {
        String body = call(as, post("/api/subjects"), json).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    /** items가 "null"이면 시험 없이, null이면 scopeItems를 빼고 보낸다. */
    private static String subjectJson(String name, String items) {
        String exam = "null".equals(items) ? "null"
                : """
                {"date":"%s","time":"10:00","scope":"3~4장","weight":"HIGH"%s}"""
                        .formatted(TODAY.plusDays(10), items == null ? "" : ",\"scopeItems\":" + items);
        return """
                {"name":"%s","color":null,"examFormat":"MIXED","difficulty":3,"studyAmount":2,"exam":%s}"""
                .formatted(name, exam);
    }
}
