package com.ddaypen.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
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
 * 일정 문구(단계 B): 규칙 일정에 AI 문구·이유를 붙이고, AI가 날짜·시간·개수·ID를 바꾸면 버리고 규칙 문구로 대체,
 * 한도·꺼짐에도 일정 생성은 끝난다. AI는 모의 공급자.
 */
class TaskPhrasingApiTest {

    static final LocalDate TODAY = LocalDate.now(SubjectService.ZONE);
    static final String MEMO = "3장은 서술형으로 꼭 나온다고 하심.";

    abstract static class Base {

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
        long ch3;

        @BeforeEach
        void setUp() throws Exception {
            jdbc.update("delete from users");
            gemini.reset();
            User u = new User("alice", "alice@example.com", "{noop}x");
            u.updateProfile(LearnerType.UNIVERSITY, new StudyMinutes(240, 240, 240, 240, 240, 240, 240));
            u = users.save(u);
            alice = new AuthUser(u.getId(), "alice");
            String body = call(post("/api/subjects"), """
                    {"name":"자료구조","color":null,"examFormat":"MIXED","difficulty":3,"studyAmount":2,
                     "exam":{"date":"%s","time":"10:00","scope":"3~4장","weight":"HIGH",
                     "scopeItems":[{"name":"3장","importance":"HIGH"},{"name":"4장","importance":"NORMAL"}]}}"""
                    .formatted(TODAY.plusDays(10))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            ch3 = ((Number) JsonPath.read(body, "$.exam.scopeItems[0].id")).longValue();
        }

        /** AI에 보낸 항목 목록(마지막 요청). 프롬프트 안의 {"tasks":[…]} JSON을 읽는다 */
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> sentLines() {
            String user = gemini.requests.get(gemini.requests.size() - 1).user();
            String tasks = user.substring(user.indexOf("{\"tasks\""));
            return (List<Map<String, Object>>) json.readValue(tasks, Map.class).get("tasks");
        }

        /** 보낸 항목마다 답을 만든다. edit으로 한 항목씩 바꿀 수 있다 */
        String answer(List<Map<String, Object>> lines, Function<Map<String, Object>, Map<String, Object>> edit) {
            List<Map<String, Object>> out = new ArrayList<>();
            for (Map<String, Object> l : lines) {
                Map<String, Object> a = new java.util.LinkedHashMap<>();
                a.put("id", l.get("id"));
                a.put("detail", l.get("title") + " 핵심 개념 정리");
                a.put("reason", l.get("dday") + " · AI 이유");
                out.add(edit.apply(a));
            }
            return json.writeValueAsString(Map.of("tasks", out));
        }

        /** 공급자가 실패하는 미리보기를 한 번 돌려 보낼 항목 목록을 얻는다(실패는 보관하지 않고 하루 한도에도 세지 않음) */
        List<Map<String, Object>> linesOnce() throws Exception {
            gemini.failCode = "SERVER";
            preview().andExpect(jsonPath("$.phrasing").value("RULE")).andExpect(jsonPath("$.phrasingCode").value("AI_FAILED"));
            List<Map<String, Object>> lines = sentLines();
            gemini.reset();
            return lines;
        }

        ResultActions preview() throws Exception {
            return call(post("/api/schedule/preview"), "{}").andExpect(status().isOk());
        }

        String acceptBody(String preview) {
            return "{\"previewHash\":\"%s\"}".formatted((String) JsonPath.read(preview, "$.previewHash"));
        }

        ResultActions call(MockHttpServletRequestBuilder req) throws Exception {
            return mvc.perform(with(req));
        }

        ResultActions call(MockHttpServletRequestBuilder req, String body) throws Exception {
            return mvc.perform(with(req.contentType(MediaType.APPLICATION_JSON).content(body)));
        }

        MockHttpServletRequestBuilder with(MockHttpServletRequestBuilder req) {
            return req.with(csrf()).with(authentication(UsernamePasswordAuthenticationToken.authenticated(alice, null, List.of())));
        }
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @Import(AiTestSupport.class)
    class 기본_설정 extends Base {

        @Test
        void 정상_문구는_미리보기에_보이고_수락하면_AI를_다시_부르지_않고_저장된다() throws Exception {
            List<Map<String, Object>> lines = linesOnce();
            gemini.responses = new ArrayList<>(List.of("```json\n" + answer(lines, a -> a) + "\n```"));

            String preview = preview()
                    .andExpect(jsonPath("$.phrasing").value("AI"))
                    .andExpect(jsonPath("$.phrasingCode").doesNotExist())
                    .andExpect(jsonPath("$.tasks[0].title").value(org.hamcrest.Matchers.startsWith("3장 학습"))) // 제목은 규칙 그대로
                    .andExpect(jsonPath("$.tasks[0].detail").value(org.hamcrest.Matchers.endsWith("핵심 개념 정리")))
                    .andExpect(jsonPath("$.tasks[0].reason.text").value(org.hamcrest.Matchers.endsWith("AI 이유")))
                    .andReturn().getResponse().getContentAsString();
            call(get("/api/tasks")).andExpect(jsonPath("$.length()").value(0)); // 수락 전에는 저장하지 않음

            preview().andExpect(jsonPath("$.phrasing").value("AI")); // 같은 일정이면 보관한 문구를 다시 쓴다
            assertThat(gemini.requests).hasSize(1);
            assertThat(gemini.readOnlyTxCalls).isZero(); // AI 사용 기록을 써야 하므로 읽기 전용 트랜잭션 밖에서 부른다

            call(post("/api/schedule/accept"), acceptBody(preview)).andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].detail").value(org.hamcrest.Matchers.endsWith("핵심 개념 정리")))
                    .andExpect(jsonPath("$[0].reasonText").value(org.hamcrest.Matchers.endsWith("AI 이유")))
                    .andExpect(jsonPath("$[0].reasonCode").isNotEmpty());
            assertThat(gemini.requests).hasSize(1); // 수락할 때 AI를 다시 부르지 않음
            call(get("/api/tasks")).andExpect(jsonPath("$[0].detail").value(org.hamcrest.Matchers.endsWith("핵심 개념 정리")));
        }

        @Test
        void 같은_미리보기가_동시에_오면_AI는_한_번만_부르고_결과를_같이_쓴다() throws Exception {
            // 개발 모드 React StrictMode가 화면을 열 때 미리보기를 두 번 동시에 부른 일(2026-11-19 호출 기록)
            List<Map<String, Object>> lines = linesOnce();
            gemini.responses = new ArrayList<>(List.of(answer(lines, a -> a)));
            java.util.concurrent.CountDownLatch called = new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
            gemini.beforeReply = () -> { // 첫 호출의 AI 응답을 붙잡아 두는 동안 두 번째 미리보기가 들어온다
                called.countDown();
                try {
                    release.await(5, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            };
            java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
            try {
                java.util.concurrent.Callable<String> open = () -> preview().andReturn().getResponse().getContentAsString();
                var first = pool.submit(open);
                assertThat(called.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
                var second = pool.submit(open);
                Thread.sleep(300); // 고치기 전에는 이 사이에 두 번째 요청이 AI를 또 불렀다
                release.countDown();
                assertThat(first.get(10, java.util.concurrent.TimeUnit.SECONDS)).contains("\"phrasing\":\"AI\"");
                assertThat(second.get(10, java.util.concurrent.TimeUnit.SECONDS)).contains("\"phrasing\":\"AI\"");
            } finally {
                pool.shutdownNow();
            }
            assertThat(gemini.requests).hasSize(1);
        }

        @Test
        void 날짜를_바꾼_응답은_버리고_한_번_재시도한_뒤_규칙_문구로_대체한다() throws Exception {
            List<Map<String, Object>> lines = linesOnce();
            String tampered = answer(lines, a -> {
                if (a.get("id").equals(lines.get(0).get("id"))) {
                    a.put("date", TODAY.plusDays(30).toString());
                }
                return a;
            });
            gemini.responses = new ArrayList<>(List.of(tampered, tampered));

            String preview = preview()
                    .andExpect(jsonPath("$.phrasing").value("RULE"))
                    .andExpect(jsonPath("$.phrasingCode").value("AI_BAD_OUTPUT"))
                    .andExpect(jsonPath("$.tasks[0].date").value(lines.get(0).get("date"))) // 날짜는 규칙 그대로
                    .andExpect(jsonPath("$.tasks[0].detail").doesNotExist())
                    .andExpect(jsonPath("$.tasks[0].reason.text").value(org.hamcrest.Matchers.startsWith("D-")))
                    .andReturn().getResponse().getContentAsString();
            assertThat(gemini.requests).hasSize(2); // 1회 재시도

            call(post("/api/schedule/accept"), acceptBody(preview)).andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].date").value(lines.get(0).get("date")))
                    .andExpect(jsonPath("$[0].detail").doesNotExist())
                    .andExpect(jsonPath("$[0].reasonText").value(org.hamcrest.Matchers.startsWith("D-")));
        }

        @Test
        void 재시도에서_맞게_답하면_AI_문구를_쓴다() throws Exception {
            List<Map<String, Object>> lines = linesOnce();
            String badMinutes = answer(lines, a -> {
                a.put("minutes", 1);
                return a;
            });
            gemini.responses = new ArrayList<>(List.of(badMinutes, answer(lines, a -> a)));
            preview().andExpect(jsonPath("$.phrasing").value("AI"));
            assertThat(gemini.requests).hasSize(2);
        }

        @Test
        void 모르는_ID_항목_수_변경_중복_빈_문구_긴_문구는_모두_버린다() throws Exception {
            List<Map<String, Object>> lines = linesOnce();
            String unknownId = answer(lines, a -> {
                if (a.get("id").equals(lines.get(0).get("id"))) {
                    a.put("id", "T999");
                }
                return a;
            });
            String fewer = answer(lines.subList(1, lines.size()), a -> a);
            String duplicate = answer(lines, a -> {
                a.put("id", lines.get(0).get("id"));
                return a;
            });
            String empty = answer(lines, a -> {
                a.put("detail", " ");
                return a;
            });
            String tooLong = answer(lines, a -> {
                a.put("reason", "가".repeat(TaskPhraser.MAX_REASON + 1));
                return a;
            });
            for (String bad : List.of(unknownId, fewer, duplicate, empty, tooLong)) {
                gemini.reset();
                gemini.responses = new ArrayList<>(List.of(bad, bad));
                preview().andExpect(jsonPath("$.phrasing").value("RULE"))
                        .andExpect(jsonPath("$.phrasingCode").value("AI_BAD_OUTPUT"))
                        .andExpect(jsonPath("$.tasks[0].detail").doesNotExist());
            }
        }

        @Test
        void 확인한_메모의_중요도와_출제_형태를_보내고_메모_원문은_보내지_않는다() throws Exception {
            String note = call(post("/api/subjects/" + subjectId() + "/notes"), "{\"content\":\"" + MEMO + "\"}")
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            long noteId = ((Number) JsonPath.read(note, "$.id")).longValue();
            gemini.responses = new ArrayList<>(List.of("""
                    {"items":[{"scopeItemId":%d,"newName":null,"importance":"HIGH","examFormat":"ESSAY","evidence":["%s"]}],
                     "cautions":[],"questions":[]}""".formatted(ch3, MEMO)));
            call(post("/api/notes/" + noteId + "/analyze"), "{\"mode\":\"AI\"}").andExpect(status().isOk());
            call(post("/api/notes/" + noteId + "/confirm"), "{}").andExpect(status().isOk());
            gemini.reset();

            gemini.failCode = "SERVER";
            preview();
            List<Map<String, Object>> lines = sentLines();
            Map<String, Object> first = lines.get(0);
            assertThat(first.get("title").toString()).startsWith("3장");
            assertThat(first).containsEntry("importance", "HIGH").containsEntry("examFormat", "ESSAY")
                    .containsEntry("subject", "자료구조");
            assertThat(lines).allSatisfy(l -> assertThat(l.get("date")).isNotNull());
            assertThat(gemini.requests.get(gemini.requests.size() - 1).user()).doesNotContain("서술형으로 꼭");
        }

        long subjectId() throws Exception {
            return ((Number) JsonPath.read(call(get("/api/subjects")).andReturn().getResponse().getContentAsString(), "$[0].id"))
                    .longValue();
        }
    }

    @Nested
    @SpringBootTest(properties = "ddaypen.ai.daily-limit.task-phrasing=1")
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @Import(AiTestSupport.class)
    class 하루_한도_1회 extends Base {

        @Test
        void 한도를_다_쓰면_AI를_부르지_않고_규칙_문구로_일정을_만든다() throws Exception {
            List<Map<String, Object>> lines = linesOnce();
            gemini.responses = new ArrayList<>(List.of(answer(lines, a -> a)));
            String first = preview().andExpect(jsonPath("$.phrasing").value("AI")).andReturn().getResponse().getContentAsString();
            call(post("/api/schedule/accept"), acceptBody(first)).andExpect(status().isOk()); // 보관한 문구가 비워진다
            gemini.reset();

            String preview = preview()
                    .andExpect(jsonPath("$.phrasing").value("RULE"))
                    .andExpect(jsonPath("$.phrasingCode").value("AI_DAILY_LIMIT"))
                    .andExpect(jsonPath("$.tasks").isNotEmpty())
                    .andExpect(jsonPath("$.tasks[0].detail").doesNotExist())
                    .andReturn().getResponse().getContentAsString();
            assertThat(gemini.requests).isEmpty();
            call(post("/api/schedule/accept"), acceptBody(preview)).andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].reasonText").value(org.hamcrest.Matchers.startsWith("D-")));
        }
    }

    @Nested
    @SpringBootTest(properties = "ddaypen.ai.default.enabled=false")
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @Import(AiTestSupport.class)
    class 서비스_AI를_끄면 extends Base {

        @Test
        void 일정은_규칙_문구로_만들어진다() throws Exception {
            String preview = preview()
                    .andExpect(jsonPath("$.phrasing").value("RULE"))
                    .andExpect(jsonPath("$.phrasingCode").value("AI_UNAVAILABLE"))
                    .andExpect(jsonPath("$.tasks[0].title").value(org.hamcrest.Matchers.startsWith("3장 학습")))
                    .andReturn().getResponse().getContentAsString();
            assertThat(gemini.requests).isEmpty();
            call(post("/api/schedule/accept"), acceptBody(preview)).andExpect(status().isOk());
        }
    }
}
