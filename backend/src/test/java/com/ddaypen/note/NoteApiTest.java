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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 메모 저장·권한, 규칙 분석(AI 없이 끝까지), AI 분석 결과 검증, 사용자 확인 후 범위 항목 반영 */
@ExtendWith(OutputCaptureExtension.class)
class NoteApiTest {

    static final LocalDate EXAM = LocalDate.now(SubjectService.ZONE).plusDays(10);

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
            subject = ((Number) JsonPath.read(body, "$.id")).longValue();
            ch3 = ((Number) JsonPath.read(body, "$.exam.scopeItems[0].id")).longValue();
            ch4 = ((Number) JsonPath.read(body, "$.exam.scopeItems[1].id")).longValue();
        }

        ResultActions note(AuthUser as, long subjectId, String content) throws Exception {
            return call(as, post("/api/subjects/" + subjectId + "/notes"), "{\"content\":\"" + content + "\"}");
        }

        ResultActions analyze(AuthUser as, String mode) throws Exception {
            return call(as, post("/api/subjects/" + subject + "/notes/analyze"), "{\"mode\":\"" + mode + "\"}");
        }

        ResultActions call(AuthUser as, MockHttpServletRequestBuilder req) throws Exception {
            return mvc.perform(req.with(csrf()).with(authentication(
                    UsernamePasswordAuthenticationToken.authenticated(as, null, List.of()))));
        }

        ResultActions call(AuthUser as, MockHttpServletRequestBuilder req, String json) throws Exception {
            return call(as, req.contentType(MediaType.APPLICATION_JSON).content(json));
        }

        AuthUser save(String loginId) {
            User u = users.save(new User(loginId, loginId + "@example.com", "{noop}x"));
            return new AuthUser(u.getId(), loginId);
        }
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @Import(AiTestSupport.class)
    class 기본_설정 extends Base {

        @Test
        void 메모는_본인_과목에만_쓰고_고치고_지울_수_있다() throws Exception {
            long id = ((Number) JsonPath.read(note(alice, subject, "3장 꼭 나옴").andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString(), "$.id")).longValue();

            note(bob, subject, "가로채기").andExpect(status().isNotFound());
            call(bob, get("/api/subjects/" + subject + "/notes")).andExpect(status().isNotFound());
            call(bob, put("/api/notes/" + id), "{\"content\":\"x\"}").andExpect(status().isNotFound());
            call(bob, delete("/api/notes/" + id)).andExpect(status().isNotFound());

            call(alice, put("/api/notes/" + id), "{\"content\":\"3장 반드시 나옴\"}").andExpect(jsonPath("$.content").value("3장 반드시 나옴"));
            call(alice, get("/api/subjects/" + subject + "/notes")).andExpect(jsonPath("$[0].content").value("3장 반드시 나옴"));
            note(alice, subject, " ").andExpect(status().isBadRequest());
            call(alice, delete("/api/notes/" + id)).andExpect(status().isNoContent());
            call(alice, get("/api/subjects/" + subject + "/notes")).andExpect(jsonPath("$.length()").value(0));
        }

        @Test
        void 규칙_분석은_설정_파일의_사전으로_동작하고_확인해야_범위_항목에_반영된다() throws Exception {
            note(alice, subject, "3장은 꼭 나온다고 하심. 4장도 범위.").andExpect(status().isCreated());
            note(alice, subject, "6장 해시는 시험에 나온다").andExpect(status().isCreated());

            analyze(alice, "RULE").andExpect(status().isOk())
                    .andExpect(jsonPath("$.mode").value("RULE"))
                    .andExpect(jsonPath("$.findings.length()").value(2))
                    .andExpect(jsonPath("$.findings[0].scopeItemId").value(ch3))
                    .andExpect(jsonPath("$.findings[0].currentImportance").value("NORMAL"))
                    .andExpect(jsonPath("$.findings[0].importance").value("HIGH"))
                    .andExpect(jsonPath("$.findings[0].evidence[0]").value("3장은 꼭 나온다고 하심."))
                    .andExpect(jsonPath("$.findings[1].importance").value("NORMAL"))
                    .andExpect(jsonPath("$.unlinked[0]").value("6장 해시는 시험에 나온다"));
            assertThat(gemini.keysUsed).isEmpty(); // AI를 부르지 않았다

            // 분석만으로는 바뀌지 않는다
            call(alice, get("/api/subjects/" + subject)).andExpect(jsonPath("$.exam.scopeItems[0].importance").value("NORMAL"))
                    .andExpect(jsonPath("$.exam.scopeItems.length()").value(2)); // 6장을 만들지 않았다
            // 사용자가 확인하면 출처 RULE로 반영
            call(alice, put("/api/subjects/" + subject + "/scope-items"), """
                    {"items":[{"id":%d,"name":"3장","importance":"HIGH","source":"RULE"},{"id":%d,"name":"4장","importance":"NORMAL"}]}"""
                    .formatted(ch3, ch4)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.exam.scopeItems[0].importance").value("HIGH"))
                    .andExpect(jsonPath("$.exam.scopeItems[0].source").value("RULE"));
        }

        @Test
        void AI_분석은_목록에_없는_항목과_메모에_없는_근거를_버린다(CapturedOutput output) throws Exception {
            note(alice, subject, "3장은 꼭 나온다고 하심. 4장은 아마도.").andExpect(status().isCreated());
            gemini.responses.add("""
                    결과입니다: {"items":[
                      {"scopeItemId":%d,"importance":"HIGH","evidence":["3장은 꼭 나온다고 하심."]},
                      {"scopeItemId":%d,"importance":"HIGH","evidence":["4장은 서술형 100%% 출제"]},
                      {"scopeItemId":99999,"importance":"HIGH","evidence":["3장은 꼭 나온다고 하심."]}
                    ]}""".formatted(ch3, ch4));

            analyze(alice, "AI").andExpect(status().isOk())
                    .andExpect(jsonPath("$.mode").value("AI"))
                    .andExpect(jsonPath("$.findings.length()").value(1)) // 지어낸 근거(4장)·없는 항목(99999) 제외
                    .andExpect(jsonPath("$.findings[0].scopeItemId").value(ch3))
                    .andExpect(jsonPath("$.findings[0].importance").value("HIGH"));
            assertThat(output.getAll()).doesNotContain("3장은 꼭 나온다고 하심"); // 메모 원문은 로그에 없다
        }

        @Test
        void AI_응답_형식이_틀리면_한_번_더_부르고_그래도_틀리면_규칙으로_계속하기를_권한다() throws Exception {
            note(alice, subject, "3장 꼭").andExpect(status().isCreated());
            gemini.responses.add("죄송해요, JSON을 못 만들었어요");
            gemini.responses.add("{\"items\": \"잘못된 형식\"}");

            analyze(alice, "AI").andExpect(status().isBadGateway())
                    .andExpect(jsonPath("$.code").value("AI_BAD_OUTPUT"))
                    .andExpect(jsonPath("$.options[0]").value("CONTINUE_WITHOUT_AI"));
            assertThat(gemini.keysUsed).hasSize(2);
        }

        @Test
        void 범위_항목이나_메모가_없으면_먼저_넣으라고_안내한다() throws Exception {
            analyze(alice, "RULE").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("NO_NOTES"));
            call(alice, put("/api/subjects/" + subject + "/scope-items"), "{\"items\":[]}").andExpect(status().isOk());
            note(alice, subject, "3장 꼭").andExpect(status().isCreated());
            analyze(alice, "RULE").andExpect(jsonPath("$.code").value("NO_SCOPE_ITEMS"));
        }
    }

    /** 서비스 기본 AI를 끈 상태: AI 분석은 선택지 응답, "AI 없이 규칙으로 계속하기"로 끝까지 된다 */
    @Nested
    @SpringBootTest(properties = "ddaypen.ai.default.enabled=false")
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @Import(AiTestSupport.class)
    class 서비스_기본_AI를_끄면 extends Base {

        @Test
        void AI_분석은_선택지를_주고_규칙_분석은_끝까지_동작한다() throws Exception {
            note(alice, subject, "3장 반드시 공부").andExpect(status().isCreated());

            analyze(alice, "AI").andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"))
                    .andExpect(jsonPath("$.options[0]").value("CONTINUE_WITHOUT_AI"))
                    .andExpect(jsonPath("$.options[1]").value("CONNECT_OWN_KEY"));

            analyze(alice, "RULE").andExpect(status().isOk()).andExpect(jsonPath("$.findings[0].importance").value("HIGH"));
            call(alice, put("/api/subjects/" + subject + "/scope-items"), """
                    {"items":[{"id":%d,"name":"3장","importance":"HIGH","source":"RULE"},{"id":%d,"name":"4장","importance":"NORMAL"}]}"""
                    .formatted(ch3, ch4)).andExpect(jsonPath("$.exam.scopeItems[0].importance").value("HIGH"));
            // 규칙 기반 일정도 그대로 만들어진다
            call(alice, post("/api/schedule/preview"), "{}").andExpect(status().isOk());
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
            note(alice, subject, "3장 별표. 4장 꼭").andExpect(status().isCreated());
            analyze(alice, "RULE")
                    .andExpect(jsonPath("$.findings[0].importance").value("HIGH"))
                    .andExpect(jsonPath("$.findings[1].importance").value("NORMAL"));
        }
    }
}
