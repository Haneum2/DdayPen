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
import com.ddaypen.ai.AiTestSupport.MockAiProvider;
import com.ddaypen.auth.AuthController.AuthUser;
import com.ddaypen.subject.SubjectService;
import com.ddaypen.user.LearnerType;
import com.ddaypen.user.ProfileController.StudyMinutes;
import com.ddaypen.user.User;
import com.ddaypen.user.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import tools.jackson.databind.ObjectMapper;

/**
 * 일정 재조정(F8, PRD 섹션 9 재조정 규칙): 완료·고정 항목 불변, 지난 날짜 기록 불변(못 한 분량은 남은 날에),
 * 시간 부족은 보여 주고 고르게, 수락 전 미저장, 이전 재조정 스냅샷 보존, 트리거 감지, 변경 이유 문구(AI·규칙).
 * 배치는 언제나 2단계 엔진이 한다. AI는 모의 공급자(기본은 형식이 틀린 "모의 응답"이라 규칙 문구가 된다).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(AiTestSupport.class)
class ScheduleRevisionApiTest {

    static final LocalDate TODAY = LocalDate.now(SubjectService.ZONE);
    /** 추가 복습(R14)은 남는 시간에 따라 늘고 줄 수 있어 분량 비교에서 뺀다 */
    static final String BASE = "$[?(@.reasonCode != 'EXTRA_REVIEW')]";

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MockAiProvider gemini;

    @Autowired
    ObjectMapper json;

    AuthUser alice;
    long subject;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.update("delete from users"); // 과목·일정·재조정 이력은 cascade로 함께 지워진다
        gemini.reset();
        alice = save("alice", 240);
        subject = createSubject("자료구조", 10, "[{\"name\":\"3장\",\"importance\":\"HIGH\"},{\"name\":\"4장\",\"importance\":\"NORMAL\"}]");
    }

    // ---------- 처음 만들기와 안내 ----------

    @Test
    void 처음_수락하면_INITIAL_이력을_남기고_바뀐_것이_없으면_안내하지_않는다() throws Exception {
        call(get("/api/schedule/status")).andExpect(jsonPath("$.hasTasks").value(false));
        call(post("/api/schedule/preview"), "{}").andExpect(jsonPath("$.revision").doesNotExist());
        accept();

        assertThat(revisionCodes()).containsExactly("INITIAL");
        assertThat(jdbc.queryForObject("select before_json from schedule_revisions", String.class)).isEqualTo("[]");
        call(get("/api/schedule/status")).andExpect(jsonPath("$.hasTasks").value(true))
                .andExpect(jsonPath("$.reasons.length()").value(0))
                .andExpect(jsonPath("$.summary").doesNotExist());
    }

    // ---------- 완료·고정 불변 ----------

    @Test
    void 완료한_항목과_고정한_항목은_재조정에서_그대로다() throws Exception {
        String tasks = accept();
        long done = id(tasks, 0);
        long locked = id(tasks, 1);
        call(patch("/api/tasks/" + done), "{\"done\":true}").andExpect(status().isOk());
        call(patch("/api/tasks/" + locked), "{\"locked\":true}").andExpect(status().isOk());
        List<Map<String, Object>> before = rows(done, locked);

        changeExamDate(13); // 시험 날짜가 3일 늦어짐 → 다시 나눔
        call(get("/api/schedule/status"))
                .andExpect(jsonPath("$.reasons[0].code").value("EXAM_DATE"))
                .andExpect(jsonPath("$.summary").value("자료구조 시험 날짜 " + md(TODAY.plusDays(10)) + " → " + md(TODAY.plusDays(13))));
        call(post("/api/schedule/preview"), "{}")
                .andExpect(jsonPath("$.revision.reasons[0].code").value("EXAM_DATE"))
                .andExpect(jsonPath("$.revision.keptCount").value(2))
                .andExpect(jsonPath("$.revision.days").isNotEmpty());
        accept();

        assertThat(rows(done, locked)).isEqualTo(before); // id·날짜·분·제목·완료·고정 그대로
        assertThat(revisionCodes()).containsExactly("INITIAL", "EXAM_DATE");
    }

    // ---------- 지난 날짜에 못 한 항목 ----------

    @Test
    void 지난_날_못_한_항목은_기록은_그대로_두고_못_한_분량을_남은_날에_다시_나눈다() throws Exception {
        String tasks = accept();
        int total = baseMinutes(tasks);
        // 하루가 지난 상황: 첫 학습 항목을 어제로 옮겨 "어제 못 한 항목"으로 만든다
        long missed = id(tasks, 0);
        int missedMinutes = jdbc.queryForObject("select minutes from study_tasks where id = ?", Integer.class, missed);
        jdbc.update("update study_tasks set task_date = ? where id = ?", TODAY.minusDays(1), missed);
        jdbc.update("update schedule_revisions set plan_start = ?", TODAY.minusDays(2)); // 수락은 이틀 전에 했다
        Map<String, Object> record = rows(missed).get(0);

        call(get("/api/schedule/status")).andExpect(jsonPath("$.reasons[0].code").value("MISSED"))
                .andExpect(jsonPath("$.reasons[0].text").value("지난 날 못 한 1개(" + missedMinutes + "분)"));
        call(post("/api/schedule/preview"), "{}")
                .andExpect(jsonPath("$.revision.missedCount").value(1))
                .andExpect(jsonPath("$.revision.missedMinutes").value(missedMinutes));
        String after = accept();

        assertThat(rows(missed)).containsExactly(record); // 지난 기록은 그대로(날짜·미완료)
        int future = JsonPath.<List<Integer>>read(after, "$[?(@.reasonCode != 'EXTRA_REVIEW' && @.id != " + missed + ")].minutes")
                .stream().mapToInt(Integer::intValue).sum();
        assertThat(future).isEqualTo(total); // 못 한 분량이 남은 날에 다시 들어가 전체 분량이 같다
        // 이번 재조정에 반영했으니 같은 항목으로 다시 안내하지 않는다
        call(get("/api/schedule/status")).andExpect(jsonPath("$.reasons.length()").value(0));
    }

    // ---------- 시간 부족 ----------

    @Test
    void 공부_시간이_줄어_부족하면_줄이지_않고_부족한_분과_후보를_보여_준다() throws Exception {
        int total = baseMinutes(accept());
        setStudyMinutes(30);

        call(get("/api/schedule/status")).andExpect(jsonPath("$.reasons[0].code").value("STUDY_TIME"));
        String preview = call(post("/api/schedule/preview"), "{}")
                .andExpect(jsonPath("$.shortage.totalMinutes").value(org.hamcrest.Matchers.greaterThan(0)))
                .andExpect(jsonPath("$.shortage.candidates").isNotEmpty())
                .andExpect(jsonPath("$.revision.reasons[0].code").value("STUDY_TIME"))
                .andReturn().getResponse().getContentAsString();
        // 몰래 빼지 않는다: 배치 못 한 분량도 날짜 없는 항목으로 남아 전체 분량이 그대로다
        int planned = JsonPath.<List<Integer>>read(preview, "$.tasks[?(@.reason.code != 'EXTRA_REVIEW')].minutes")
                .stream().mapToInt(Integer::intValue).sum();
        assertThat(planned).isEqualTo(total);
        assertThat(JsonPath.<List<Object>>read(preview, "$.tasks[*].date")).contains((Object) null);
    }

    // ---------- 수락 전 미저장 ----------

    @Test
    void 미리보기만_하면_일정도_이력도_그대로다() throws Exception {
        accept();
        List<Map<String, Object>> before = jdbc.queryForList("select * from study_tasks order by id");
        addScopeItem("5장");

        call(get("/api/schedule/status")).andExpect(jsonPath("$.reasons[0].code").value("SCOPE"))
                .andExpect(jsonPath("$.reasons[0].text").value("자료구조 범위 항목 추가 1개"));
        call(post("/api/schedule/preview"), "{}")
                .andExpect(jsonPath("$.revision.days").isNotEmpty())
                .andExpect(jsonPath("$.revision.summary").value("자료구조 범위 항목 추가 1개"));

        assertThat(jdbc.queryForList("select * from study_tasks order by id")).isEqualTo(before);
        assertThat(revisionCodes()).containsExactly("INITIAL");
        call(get("/api/schedule/status")).andExpect(jsonPath("$.reasons[0].code").value("SCOPE")); // 아직 반영 안 됨
    }

    // ---------- 이전 스냅샷 보존 ----------

    @Test
    void 이전_재조정의_스냅샷은_다음_재조정_뒤에도_그대로_남는다() throws Exception {
        accept();
        changeExamDate(12);
        accept();
        List<Map<String, Object>> kept = jdbc.queryForList("select * from schedule_revisions order by id");

        setStudyMinutes(180);
        createSubject("운영체제", 8, "[{\"name\":\"1장\",\"importance\":\"NORMAL\"}]");
        accept();

        List<Map<String, Object>> all = jdbc.queryForList("select * from schedule_revisions order by id");
        assertThat(all).hasSize(3);
        assertThat(all.subList(0, 2)).isEqualTo(kept); // 앞의 두 줄은 한 글자도 바뀌지 않는다
        assertThat(all.get(2).get("reason_codes")).isEqualTo("SUBJECT,STUDY_TIME");
        assertThat(all.get(2).get("summary")).isEqualTo("운영체제 과목 추가 · 공부 가능 시간 변경");
        // 두 번째 재조정의 "변경 전"은 첫 수락의 "변경 후"와 같다(그 사이 일정에 손대지 않았으므로)
        assertThat(json.readTree((String) all.get(1).get("before_json")))
                .isEqualTo(json.readTree((String) all.get(0).get("after_json")));
    }

    // ---------- 변경 이유 문구 ----------

    @Test
    void 변경_이유는_AI에_재조정_사유와_바뀐_항목을_알려_쓰고_AI가_안_되면_규칙_문장으로_쓴다() throws Exception {
        accept();
        changeExamDate(13);

        // AI 실패(모의 응답 형식 틀림) → 규칙 문장: 바뀐 항목에 "다시 배치 · "
        String rule = call(post("/api/schedule/preview"), "{}").andExpect(jsonPath("$.phrasing").value("RULE"))
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(rule, "$.tasks[*].reason.text")).anyMatch(t -> t.startsWith("다시 배치 · D-"));
        String prompt = gemini.requests.get(gemini.requests.size() - 1).user();
        assertThat(prompt).contains("재조정 · 자료구조 시험 날짜").contains("\"changed\":true");

        // AI 성공: 보낸 항목마다 답하면 AI 이유를 쓰고, 수락하면 그대로 저장한다
        List<Map<String, Object>> lines = sentLines();
        List<Map<String, Object>> answer = new ArrayList<>();
        for (Map<String, Object> l : lines) {
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("id", l.get("id"));
            a.put("detail", l.get("title") + " 정리");
            a.put("reason", Boolean.TRUE.equals(l.get("changed")) ? "시험 날짜가 바뀌어 다시 나눔" : "그대로");
            answer.add(a);
        }
        gemini.reset();
        gemini.responses = new ArrayList<>(List.of(json.writeValueAsString(Map.of("tasks", answer))));
        String ai = call(post("/api/schedule/preview"), "{}").andExpect(jsonPath("$.phrasing").value("AI"))
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(ai, "$.tasks[*].reason.text")).contains("시험 날짜가 바뀌어 다시 나눔");
    }

    @Test
    void 사유가_없어도_직접_다시_조정할_수_있다() throws Exception {
        accept();
        call(post("/api/schedule/preview"), "{}").andExpect(jsonPath("$.revision.reasons.length()").value(0))
                .andExpect(jsonPath("$.revision.summary").value("직접 다시 조정"));
        accept();
        assertThat(revisionCodes()).containsExactly("INITIAL", "REQUEST");
    }

    // ---------- 도우미 ----------

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> sentLines() {
        String user = gemini.requests.get(gemini.requests.size() - 1).user();
        return (List<Map<String, Object>>) json.readValue(user.substring(user.indexOf("{\"tasks\"")), Map.class).get("tasks");
    }

    private String accept() throws Exception {
        String preview = call(post("/api/schedule/preview"), "{}").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String hash = JsonPath.read(preview, "$.previewHash");
        return call(post("/api/schedule/accept"), "{\"previewHash\":\"%s\"}".formatted(hash))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private List<String> revisionCodes() {
        return jdbc.queryForList("select reason_codes from schedule_revisions order by id", String.class);
    }

    private List<Map<String, Object>> rows(Long... ids) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Long id : ids) {
            out.add(jdbc.queryForMap("select id, task_date, minutes, title, kind, done, locked from study_tasks where id = ?", id));
        }
        return out;
    }

    private static int baseMinutes(String tasks) {
        return JsonPath.<List<Integer>>read(tasks, BASE + ".minutes").stream().mapToInt(Integer::intValue).sum();
    }

    /** 추가 복습을 뺀 index번째 항목의 id(날짜순) */
    private static long id(String tasks, int index) {
        List<Number> ids = JsonPath.read(tasks, BASE + ".id");
        return ids.get(index).longValue();
    }

    private void changeExamDate(int days) throws Exception {
        call(put("/api/subjects/" + subject + "/exam"),
                "{\"date\":\"%s\",\"time\":\"10:00\",\"scope\":\"3~4장\",\"weight\":\"HIGH\"}".formatted(TODAY.plusDays(days)))
                .andExpect(status().isOk());
    }

    private void addScopeItem(String name) throws Exception {
        String body = call(get("/api/subjects/" + subject)).andReturn().getResponse().getContentAsString();
        List<Map<String, Object>> items = new ArrayList<>(JsonPath.read(body, "$.exam.scopeItems"));
        items.add(Map.of("name", name, "importance", "NORMAL"));
        call(put("/api/subjects/" + subject + "/scope-items"), json.writeValueAsString(Map.of("items", items)))
                .andExpect(status().isOk());
    }

    private void setStudyMinutes(int m) {
        users.findById(alice.id()).ifPresent(u -> {
            u.updateProfile(LearnerType.UNIVERSITY, new StudyMinutes(m, m, m, m, m, m, m));
            users.save(u);
        });
    }

    private long createSubject(String name, int days, String items) throws Exception {
        String body = call(post("/api/subjects"), """
                {"name":"%s","color":null,"examFormat":"MIXED","difficulty":3,"studyAmount":2,
                 "exam":{"date":"%s","time":"10:00","scope":"범위","weight":"HIGH","scopeItems":%s}}"""
                .formatted(name, TODAY.plusDays(days), items)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private AuthUser save(String loginId, int minutes) {
        User u = new User(loginId, loginId + "@example.com", "{noop}x");
        u.updateProfile(LearnerType.UNIVERSITY, new StudyMinutes(minutes, minutes, minutes, minutes, minutes, minutes, minutes));
        u = users.save(u);
        return new AuthUser(u.getId(), loginId);
    }

    private static String md(LocalDate d) {
        return d.getMonthValue() + "/" + d.getDayOfMonth();
    }

    private ResultActions call(MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(with(req));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String body) throws Exception {
        return mvc.perform(with(req.contentType(MediaType.APPLICATION_JSON).content(body)));
    }

    private MockHttpServletRequestBuilder with(MockHttpServletRequestBuilder req) {
        return req.with(csrf()).with(authentication(UsernamePasswordAuthenticationToken.authenticated(alice, null, List.of())));
    }
}
