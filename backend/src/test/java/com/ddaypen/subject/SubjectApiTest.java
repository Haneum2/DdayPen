package com.ddaypen.subject;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ddaypen.auth.AuthController.AuthUser;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SubjectApiTest {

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
        jdbc.update("delete from users"); // subjects·exams·tokens는 cascade로 함께 지워진다
        alice = save("alice");
        bob = save("bob");
    }

    // ---------- 권한: 다른 사용자의 데이터 ----------

    @Test
    void 다른_사용자의_과목은_조회_수정_삭제_시험입력_모두_404() throws Exception {
        long aliceSubject = createSubject(alice, "자료구조", TODAY.plusDays(10));

        call(bob, get("/api/subjects/" + aliceSubject)).andExpect(status().isNotFound());
        call(bob, put("/api/subjects/" + aliceSubject), subjectJson("가로채기", TODAY.plusDays(3)))
                .andExpect(status().isNotFound());
        call(bob, put("/api/subjects/" + aliceSubject + "/exam"), examJson(TODAY.plusDays(1), "1장"))
                .andExpect(status().isNotFound());
        call(bob, delete("/api/subjects/" + aliceSubject)).andExpect(status().isNotFound());

        // alice의 과목은 그대로다
        call(alice, get("/api/subjects/" + aliceSubject))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("자료구조"))
                .andExpect(jsonPath("$.exam.date").value(TODAY.plusDays(10).toString()));
    }

    @Test
    void 목록에는_내_과목만_시험이_가까운_순으로_나온다() throws Exception {
        createSubject(alice, "운영체제", TODAY.plusDays(20));
        createSubject(alice, "자료구조", TODAY.plusDays(5));
        call(alice, post("/api/subjects"), subjectJson("시험없는과목", null)).andExpect(status().isCreated());
        createSubject(bob, "bob의과목", TODAY.plusDays(1));

        call(alice, get("/api/subjects"))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].name").value("자료구조"))
                .andExpect(jsonPath("$[1].name").value("운영체제"))
                .andExpect(jsonPath("$[2].name").value("시험없는과목"));
        call(bob, get("/api/subjects")).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void 프로필은_본인_것만_바뀐다() throws Exception {
        call(alice, put("/api/profile"), profileJson(120, "UNIVERSITY")).andExpect(status().isOk());

        call(alice, get("/api/profile")).andExpect(jsonPath("$.studyMinutes.mon").value(120));
        call(bob, get("/api/profile"))
                .andExpect(jsonPath("$.learnerType").value("UNIVERSITY")) // 기본값
                .andExpect(jsonPath("$.studyMinutes.mon").doesNotExist());
    }

    @Test
    void 로그인하지_않으면_401() throws Exception {
        mvc.perform(get("/api/subjects")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/profile")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/subjects").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(subjectJson("과목", null))).andExpect(status().isUnauthorized());
    }

    // ---------- 입력 검증 ----------

    @Test
    void 시험_날짜가_과거면_거부하고_오늘은_허용() throws Exception {
        call(alice, post("/api/subjects"), subjectJson("자료구조", TODAY.minusDays(1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EXAM_DATE_PAST"));
        call(alice, get("/api/subjects")).andExpect(jsonPath("$.length()").value(0)); // 과목도 만들어지지 않음

        long id = createSubject(alice, "자료구조", TODAY);
        call(alice, put("/api/subjects/" + id + "/exam"), examJson(TODAY.minusDays(3), "1장"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EXAM_DATE_PAST"));
    }

    @Test
    void 시험_날짜는_10년_뒤_해까지만_받는다() throws Exception {
        // 상한이 없으면 2999년 같은 날짜로 일정 미리보기가 날마다 돌아 수십 초 걸렸다(점검 2026-11-19)
        LocalDate last = LocalDate.of(TODAY.getYear() + 10, 12, 31);
        call(alice, post("/api/subjects"), subjectJson("먼 미래", last.plusDays(1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EXAM_DATE_TOO_FAR"));
        long id = createSubject(alice, "자료구조", last); // 화면 휠의 마지막 날은 된다
        call(alice, put("/api/subjects/" + id + "/exam"), examJson(LocalDate.of(2999, 12, 31), "1장"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EXAM_DATE_TOO_FAR"));
    }

    @Test
    void 시험이_지난_과목도_날짜를_안_바꾸면_범위는_고칠_수_있다() throws Exception {
        long id = createSubject(alice, "자료구조", TODAY.plusDays(1));
        jdbc.update("update exams set exam_date = ?", TODAY.minusDays(2)); // 시간이 흘러 시험이 지난 상황

        call(alice, put("/api/subjects/" + id + "/exam"), examJson(TODAY.minusDays(2), "3장~5장"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exam.scope").value("3장~5장"));
    }

    @Test
    void 범위를_벗어난_값과_빈_과목명은_거부() throws Exception {
        String valid = subjectJson("자료구조", TODAY.plusDays(3));
        call(alice, post("/api/subjects"), valid.replace("\"difficulty\":3", "\"difficulty\":6"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("difficulty"));
        call(alice, post("/api/subjects"), valid.replace("\"studyAmount\":2", "\"studyAmount\":0"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("studyAmount"));
        call(alice, post("/api/subjects"), valid.replace("\"color\":null", "\"color\":7"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("color"));
        call(alice, post("/api/subjects"), valid.replace("\"name\":\"자료구조\"", "\"name\":\"  \""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("name"));
        call(alice, post("/api/subjects"), valid.replace("\"weight\":\"HIGH\"", "\"weight\":\"HUGE\""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        call(alice, post("/api/subjects"), valid.replace("\"scope\":\"3장\"", "\"scope\":\"" + "가".repeat(501) + "\""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("exam.scope"));
        call(alice, put("/api/profile"), profileJson(1441, "UNIVERSITY")).andExpect(status().isBadRequest());
        call(alice, put("/api/profile"), profileJson(-1, "UNIVERSITY")).andExpect(status().isBadRequest());
    }

    @Test
    void 같은_사용자는_과목명이_겹칠_수_없지만_다른_사용자와는_겹쳐도_된다() throws Exception {
        createSubject(alice, "자료구조", null);
        call(alice, post("/api/subjects"), subjectJson(" 자료구조 ", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBJECT_NAME_TAKEN"));
        call(bob, post("/api/subjects"), subjectJson("자료구조", null)).andExpect(status().isCreated());
    }

    @Test
    void 수정에서_exam을_null로_보내면_시험_정보가_지워지고_삭제하면_사라진다() throws Exception {
        long id = createSubject(alice, "자료구조", TODAY.plusDays(3));
        call(alice, put("/api/subjects/" + id), subjectJson("자료구조2", null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("자료구조2"))
                .andExpect(jsonPath("$.exam").doesNotExist());

        call(alice, delete("/api/subjects/" + id)).andExpect(status().isNoContent());
        call(alice, get("/api/subjects/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void 색을_안_고르면_안_쓴_색을_차례로_준다() throws Exception {
        call(alice, post("/api/subjects"), subjectJson("A", null)).andExpect(jsonPath("$.color").value(1));
        call(alice, post("/api/subjects"), subjectJson("B", null)).andExpect(jsonPath("$.color").value(2));
    }

    // ---------- helpers ----------

    private AuthUser save(String loginId) {
        User u = users.save(new User(loginId, loginId + "@example.com", "{noop}x"));
        return new AuthUser(u.getId(), loginId);
    }

    private ResultActions call(AuthUser as, MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(as(as, req));
    }

    private ResultActions call(AuthUser as, MockHttpServletRequestBuilder req, String json) throws Exception {
        return mvc.perform(as(as, req.contentType(MediaType.APPLICATION_JSON).content(json)));
    }

    private RequestBuilder as(AuthUser user, MockHttpServletRequestBuilder req) {
        return req.with(csrf()).with(authentication(
                UsernamePasswordAuthenticationToken.authenticated(user, null, List.of())));
    }

    private long createSubject(AuthUser as, String name, LocalDate examDate) throws Exception {
        String body = call(as, post("/api/subjects"), subjectJson(name, examDate))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private static String subjectJson(String name, LocalDate examDate) {
        String exam = examDate == null ? "null" : examJson(examDate, "3장");
        return """
                {"name":"%s","color":null,"examFormat":"MIXED","difficulty":3,"studyAmount":2,"exam":%s}"""
                .formatted(name, exam);
    }

    private static String examJson(LocalDate date, String scope) {
        return """
                {"date":"%s","time":"10:30","scope":"%s","weight":"HIGH"}""".formatted(date, scope);
    }

    private static String profileJson(int minutes, String learnerType) {
        return """
                {"learnerType":"%s","studyMinutes":{"mon":%d,"tue":60,"wed":60,"thu":60,"fri":60,"sat":180,"sun":180}}"""
                .formatted(learnerType, minutes);
    }
}
