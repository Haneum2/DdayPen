package com.ddaypen.note;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ddaypen.ai.AiTestSupport;
import com.ddaypen.ai.AiTestSupport.MockAiProvider;
import com.ddaypen.auth.AuthController.AuthUser;
import com.ddaypen.subject.SubjectService;
import com.ddaypen.user.User;
import com.ddaypen.user.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 메모(F4)와 메모별 분석(F5): 정상 분석·형식 오류·재시도·실패 시 기존 값 유지·확인 전 미반영·확인 후 반영·같은 입력 재사용·권한,
 * 그리고 AI를 못 쓸 때 직접 입력(규칙 제안값)으로 대체. AI는 모의 공급자.
 */
@ExtendWith(OutputCaptureExtension.class)
class NoteApiTest {

    static final LocalDate EXAM = LocalDate.now(SubjectService.ZONE).plusDays(10);
    static final String MEMO = "3장은 서술형으로 꼭 나온다고 하심. 6장 해시도 시험에 나옴. 계산기는 못 씀.";

    abstract static class Base {

        @Autowired
        MockMvc mvc;

        @Autowired
        UserRepository users;

        @Autowired
        JdbcTemplate jdbc;

        @Autowired
        MockAiProvider gemini;

        AuthUser alice;
        AuthUser bob;
        long subject;
        long ch3;
        long ch4;

        @BeforeEach
        void setUp() throws Exception {
            jdbc.update("delete from users");
            gemini.reset();
            alice = save("alice");
            bob = save("bob");
            String body = call(alice, post("/api/subjects"), """
                    {"name":"자료구조","examFormat":"MIXED","difficulty":3,"studyAmount":3,
                     "exam":{"date":"%s","time":null,"scope":"3장, 4장","weight":"NORMAL",
                             "scopeItems":[{"name":"3장","importance":"NORMAL"},{"name":"4장","importance":"NORMAL"}]}}"""
                    .formatted(EXAM)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            subject = id(body, "$.id");
            ch3 = id(body, "$.exam.scopeItems[0].id");
            ch4 = id(body, "$.exam.scopeItems[1].id");
        }

        long note(String content) throws Exception {
            return id(call(alice, post("/api/subjects/" + subject + "/notes"), json(content)).andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString(), "$.id");
        }

        ResultActions analyze(AuthUser as, long noteId, String mode) throws Exception {
            return call(as, post("/api/notes/" + noteId + "/analyze"), "{\"mode\":\"" + mode + "\"}");
        }

        ResultActions subjectView() throws Exception {
            return call(alice, get("/api/subjects/" + subject));
        }

        String previewHash() throws Exception {
            return JsonPath.read(call(alice, post("/api/schedule/preview"), "{}").andReturn().getResponse().getContentAsString(),
                    "$.previewHash");
        }

        static String json(String content) {
            return "{\"content\":\"" + content.replace("\"", "\\\"") + "\"}";
        }

        static long id(String body, String path) {
            return ((Number) JsonPath.read(body, path)).longValue();
        }

        ResultActions call(AuthUser as, MockHttpServletRequestBuilder req) throws Exception {
            return mvc.perform(req.with(csrf()).with(authentication(
                    UsernamePasswordAuthenticationToken.authenticated(as, null, List.of()))));
        }

        ResultActions call(AuthUser as, MockHttpServletRequestBuilder req, String body) throws Exception {
            return call(as, req.contentType(MediaType.APPLICATION_JSON).content(body));
        }

        AuthUser save(String loginId) {
            User u = users.save(new User(loginId, loginId + "@example.com", "{noop}x"));
            return new AuthUser(u.getId(), loginId);
        }

        /** 모의 AI 응답: 기존 항목(3장), 메모에 나온 새 항목(6장), 지어낸 것들(버려져야 함) */
        String aiResponse() {
            return """
                    {"items":[
                      {"scopeItemId":%d,"newName":null,"importance":"HIGH","examFormat":"ESSAY","evidence":["3장은 서술형으로 꼭 나온다고 하심."]},
                      {"scopeItemId":null,"newName":"6장 해시","importance":"HIGH","examFormat":null,"evidence":["6장 해시도 시험에 나옴."]},
                      {"scopeItemId":%d,"newName":null,"importance":"HIGH","examFormat":"PROOF","evidence":["4장은 증명 문제가 나온다"]},
                      {"scopeItemId":null,"newName":"7장","importance":"HIGH","examFormat":null,"evidence":["3장은 서술형으로 꼭 나온다고 하심."]},
                      {"scopeItemId":99999,"newName":null,"importance":"HIGH","examFormat":"ORAL","evidence":["6장 해시도 시험에 나옴."]}
                    ],
                     "cautions":[{"text":"계산기 사용 금지","evidence":["계산기는 못 씀."]},{"text":"오픈북","evidence":["오픈북이라고 하심"]}],
                     "questions":["6장도 이번 시험 범위인가요?"]}""".formatted(ch3, ch4);
        }
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @Import(AiTestSupport.class)
    class 기본_설정 extends Base {

        @Test
        void 메모는_본인_과목에만_쓰고_고치고_지울_수_있고_남의_메모는_분석_확인도_못_한다() throws Exception {
            long id = note("3장 꼭 나옴");
            call(bob, post("/api/subjects/" + subject + "/notes"), json("가로채기")).andExpect(status().isNotFound());
            call(bob, put("/api/notes/" + id), json("x")).andExpect(status().isNotFound());
            call(bob, delete("/api/notes/" + id)).andExpect(status().isNotFound());
            analyze(bob, id, "RULE").andExpect(status().isNotFound());
            call(bob, post("/api/notes/" + id + "/confirm"), "{}").andExpect(status().isNotFound());

            call(alice, put("/api/notes/" + id), json("3장 반드시 나옴")).andExpect(jsonPath("$.content").value("3장 반드시 나옴"));
            call(alice, get("/api/subjects/" + subject + "/notes"))
                    .andExpect(jsonPath("$[0].analysisStatus").value("NONE"))
                    .andExpect(jsonPath("$[0].analysis").doesNotExist());
            call(alice, delete("/api/notes/" + id)).andExpect(status().isNoContent());
        }

        @Test
        void 정상_분석_프롬프트_파일로_보내고_메모에_없는_것은_버린다(CapturedOutput output) throws Exception {
            long id = note(MEMO);
            gemini.responses.add("분석 결과: " + aiResponse());

            analyze(alice, id, "AI").andExpect(status().isOk())
                    .andExpect(jsonPath("$.analysisStatus").value("ANALYZED"))
                    .andExpect(jsonPath("$.analysisMode").value("AI"))
                    .andExpect(jsonPath("$.analysis.items.length()").value(2))
                    .andExpect(jsonPath("$.analysis.items[0].scopeItemId").value(ch3))
                    .andExpect(jsonPath("$.analysis.items[0].importance").value("HIGH"))
                    .andExpect(jsonPath("$.analysis.items[0].examFormat").value("ESSAY"))
                    .andExpect(jsonPath("$.analysis.items[0].evidence[0]").value("3장은 서술형으로 꼭 나온다고 하심."))
                    .andExpect(jsonPath("$.analysis.items[1].newName").value("6장 해시")) // 메모에 이름이 나온 새 항목만
                    .andExpect(jsonPath("$.analysis.cautions.length()").value(1)) // 메모에 없는 "오픈북"은 버림
                    .andExpect(jsonPath("$.analysis.cautions[0].text").value("계산기 사용 금지"))
                    .andExpect(jsonPath("$.analysis.questions[0]").value("6장도 이번 시험 범위인가요?"));

            // 프롬프트는 파일에서 읽어 채운다(코드에 문구가 없다)
            String systemFile = new String(new ClassPathResource("prompts/memo-analysis.system.txt").getInputStream()
                    .readAllBytes(), StandardCharsets.UTF_8).strip();
            assertThat(gemini.requests.get(0).system()).isEqualTo(systemFile);
            assertThat(gemini.requests.get(0).json()).isTrue();
            assertThat(gemini.requests.get(0).user()).contains("과목: 자료구조", ch3 + ": 3장", ch4 + ": 4장", MEMO)
                    .doesNotContain("{{");
            assertThat(output.getAll()).doesNotContain("3장은 서술형으로 꼭"); // 원문은 로그에 없다
        }

        @Test
        void 형식이_틀리면_한_번_더_불러_성공한다() throws Exception {
            long id = note(MEMO);
            gemini.responses.add("죄송해요, 지금은 JSON을 못 만들어요");
            gemini.responses.add(aiResponse());

            analyze(alice, id, "AI").andExpect(status().isOk()).andExpect(jsonPath("$.analysis.items.length()").value(2));
            assertThat(gemini.keysUsed).hasSize(2);
        }

        @Test
        void 두_번_다_틀리면_기존_분석과_범위_항목을_그대로_두고_안내한다() throws Exception {
            long id = note(MEMO);
            analyze(alice, id, "RULE").andExpect(jsonPath("$.analysisMode").value("RULE")); // 이전 분석
            gemini.responses.add("{\"items\": \"형식 오류\"}");
            gemini.responses.add("```json\n{망가진 JSON\n```");

            analyze(alice, id, "AI").andExpect(status().isBadGateway())
                    .andExpect(jsonPath("$.code").value("AI_BAD_OUTPUT"))
                    .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("그대로")))
                    .andExpect(jsonPath("$.options[0]").value("CONTINUE_WITHOUT_AI"));
            assertThat(gemini.keysUsed).hasSize(2);

            call(alice, get("/api/subjects/" + subject + "/notes"))
                    .andExpect(jsonPath("$[0].analysisMode").value("RULE"))
                    .andExpect(jsonPath("$[0].analysisStatus").value("ANALYZED"));
            subjectView().andExpect(jsonPath("$.exam.scopeItems[0].importance").value("NORMAL"));
            // 실패한 호출도 기록은 남는다(한도 계산·원인 파악용, 원문 없음)
            assertThat(jdbc.queryForObject("select count(*) from ai_usage_logs", Integer.class)).isEqualTo(2);
        }

        @Test
        void 확인_전_분석_결과는_범위_항목과_일정에_반영되지_않는다() throws Exception {
            long id = note(MEMO);
            String before = previewHash();
            gemini.responses.add(aiResponse());
            analyze(alice, id, "AI").andExpect(jsonPath("$.analysisStatus").value("ANALYZED"));

            subjectView().andExpect(jsonPath("$.exam.scopeItems.length()").value(2)) // 6장을 만들지 않았다
                    .andExpect(jsonPath("$.exam.scopeItems[0].importance").value("NORMAL"));
            assertThat(previewHash()).isEqualTo(before);
        }

        @Test
        void 확인하면_중요도를_반영하고_AI가_만든_새_항목은_출처_AI로_저장한다() throws Exception {
            long id = note(MEMO);
            String before = previewHash();
            gemini.responses.add(aiResponse());
            analyze(alice, id, "AI");

            call(alice, post("/api/notes/" + id + "/confirm"), """
                    {"items":[{"scopeItemId":%d,"importance":"HIGH"},{"scopeItemId":%d,"importance":"UNSURE"}],
                     "newItems":[{"name":"6장 해시","importance":"HIGH","fromAnalysis":true},
                                 {"name":"부록","importance":"NORMAL","fromAnalysis":false}]}""".formatted(ch3, ch4))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.analysisStatus").value("CONFIRMED"))
                    .andExpect(jsonPath("$.confirmedAt").exists());

            subjectView()
                    .andExpect(jsonPath("$.exam.scopeItems.length()").value(4))
                    .andExpect(jsonPath("$.exam.scopeItems[0].importance").value("HIGH"))
                    .andExpect(jsonPath("$.exam.scopeItems[0].source").value("AI")) // AI 제안 그대로 확인
                    .andExpect(jsonPath("$.exam.scopeItems[1].importance").value("UNSURE"))
                    .andExpect(jsonPath("$.exam.scopeItems[1].source").value("MANUAL")) // 사용자가 직접 정함
                    .andExpect(jsonPath("$.exam.scopeItems[2].name").value("6장 해시"))
                    .andExpect(jsonPath("$.exam.scopeItems[2].source").value("AI")) // AI가 새로 만든 항목
                    .andExpect(jsonPath("$.exam.scopeItems[3].name").value("부록"))
                    .andExpect(jsonPath("$.exam.scopeItems[3].source").value("MANUAL"));
            assertThat(previewHash()).isNotEqualTo(before); // 확인한 뒤에야 일정 계산이 바뀐다
        }

        @Test
        void 분석_전에는_확인할_수_없고_다른_과목_항목은_반영할_수_없다() throws Exception {
            long id = note(MEMO);
            call(alice, post("/api/notes/" + id + "/confirm"), "{}").andExpect(jsonPath("$.code").value("NOT_ANALYZED"));
            analyze(alice, id, "RULE");
            call(alice, post("/api/notes/" + id + "/confirm"), "{\"items\":[{\"scopeItemId\":99999,\"importance\":\"HIGH\"}]}")
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SCOPE_ITEM_NOT_FOUND"));
        }

        @Test
        void 같은_입력이면_AI를_다시_부르지_않고_메모를_고치면_분석이_초기화된다() throws Exception {
            long id = note(MEMO);
            gemini.responses.add(aiResponse());
            analyze(alice, id, "AI").andExpect(status().isOk());
            analyze(alice, id, "AI").andExpect(status().isOk()).andExpect(jsonPath("$.analysis.items.length()").value(2));
            assertThat(gemini.keysUsed).hasSize(1);

            call(alice, put("/api/notes/" + id), json(MEMO + " 4장도 중요."))
                    .andExpect(jsonPath("$.analysisStatus").value("NONE"))
                    .andExpect(jsonPath("$.analysis").doesNotExist());
            gemini.responses.add(aiResponse());
            analyze(alice, id, "AI").andExpect(status().isOk());
            assertThat(gemini.keysUsed).hasSize(2);
        }

        @Test
        void 규칙_분석도_같은_구조로_출제_형태를_찾고_새_항목은_만들지_않는다() throws Exception {
            long id = note(MEMO);
            analyze(alice, id, "RULE").andExpect(status().isOk())
                    .andExpect(jsonPath("$.analysis.items.length()").value(1))
                    .andExpect(jsonPath("$.analysis.items[0].importance").value("HIGH"))
                    .andExpect(jsonPath("$.analysis.items[0].examFormat").value("ESSAY"))
                    .andExpect(jsonPath("$.analysis.questions[0]").value(org.hamcrest.Matchers.containsString("6장 해시도 시험에 나옴.")));
            assertThat(gemini.keysUsed).isEmpty();
        }
    }

    /** 서비스 기본 AI를 쓸 수 없을 때: AI 분석은 선택지 응답, 직접 입력(규칙 제안값을 고쳐 확인)으로 끝까지 된다 */
    @Nested
    @SpringBootTest(properties = "ddaypen.ai.default.enabled=false")
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @Import(AiTestSupport.class)
    class 서비스_기본_AI를_끄면 extends Base {

        @Test
        void AI_분석은_선택지를_주고_직접_입력으로_범위와_중요도를_정할_수_있다() throws Exception {
            long id = note(MEMO);
            analyze(alice, id, "AI").andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"))
                    .andExpect(jsonPath("$.options[0]").value("ASK_MY_AI"))
                    .andExpect(jsonPath("$.options[1]").value("CONTINUE_WITHOUT_AI"));
            call(alice, get("/api/subjects/" + subject + "/notes")).andExpect(jsonPath("$[0].analysisStatus").value("NONE"));

            analyze(alice, id, "RULE").andExpect(status().isOk());
            call(alice, post("/api/notes/" + id + "/confirm"), """
                    {"items":[{"scopeItemId":%d,"importance":"HIGH"},{"scopeItemId":%d,"importance":"NORMAL"}],
                     "newItems":[{"name":"6장","importance":"HIGH","fromAnalysis":false}]}""".formatted(ch3, ch4))
                    .andExpect(jsonPath("$.analysisStatus").value("CONFIRMED"));
            subjectView().andExpect(jsonPath("$.exam.scopeItems[0].source").value("RULE"))
                    .andExpect(jsonPath("$.exam.scopeItems[2].name").value("6장"))
                    .andExpect(jsonPath("$.exam.scopeItems[2].source").value("MANUAL"));
            assertThat(gemini.keysUsed).isEmpty();
        }
    }

    /** 사전 값을 설정으로만 바꿔도(코드 수정 없음) 결과가 바뀐다 */
    @Nested
    @SpringBootTest(properties = "ddaypen.memo-rules.emphasis=별표")
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @Import(AiTestSupport.class)
    class 사전을_설정으로_바꾸면 extends Base {

        @Test
        void 새_강조_표현만_높음이_된다() throws Exception {
            long id = note("3장 별표. 4장 꼭");
            analyze(alice, id, "RULE")
                    .andExpect(jsonPath("$.analysis.items[0].importance").value("HIGH"))
                    .andExpect(jsonPath("$.analysis.items[1].importance").value("NORMAL"));
        }
    }
}
