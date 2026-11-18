package com.ddaypen.note;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ddaypen.ai.AiTestSupport;
import com.ddaypen.ai.AiTestSupport.MutableClock;
import com.ddaypen.auth.AuthController.AuthUser;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

/**
 * "내 AI에 물어보기": 프롬프트 내보내기(요청 ID) → AI 앱의 답 붙여 넣기 → 모두 검증 → 확인 전 분석 결과.
 * 붙여 넣은 값은 믿지 않는다: 코드 블록·앞뒤 설명 처리, JSON 아님, 필드 누락, 모르는 항목 ID, 허용 밖 중요도, 긴 문자열,
 * 요청 ID 불일치·만료·남의 ID·재사용·메모 변경, 근거 미일치 표시, 확인 전 미반영, 서비스 한도 미차감, 분당 제한.
 */
@ExtendWith(OutputCaptureExtension.class)
class ExchangeApiTest {

    static final String MEMO = "3장은 서술형으로 꼭 나온다고 하심. 4장은 아마 객관식. 조교 연락처 010-1234-5678.";

    abstract static class ExchangeBase extends NoteApiTest.Base {

        @Autowired
        MutableClock clock;

        final ObjectMapper mapper = new ObjectMapper();

        /** 1단계: 요청 ID와 프롬프트 */
        String[] export(AuthUser as, long noteId) throws Exception {
            String body = call(as, post("/api/notes/" + noteId + "/exchange")).andExpect(status().isOk()).andReturn()
                    .getResponse().getContentAsString(StandardCharsets.UTF_8);
            return new String[] {JsonPath.read(body, "$.requestId"), JsonPath.read(body, "$.prompt")};
        }

        /** 3단계: 붙여 넣기 */
        ResultActions paste(AuthUser as, long noteId, String text) throws Exception {
            return call(as, post("/api/notes/" + noteId + "/exchange/import"), mapper.writeValueAsString(java.util.Map.of("text", text)));
        }

        String answer(String requestId) {
            return """
                    {"requestId":"%s","items":[
                      {"scopeItemId":%d,"newName":null,"importance":"HIGH","examFormat":"ESSAY","evidence":["3장은 서술형으로 꼭 나온다고 하심."]},
                      {"scopeItemId":%d,"newName":null,"importance":"UNSURE","examFormat":"MULTIPLE_CHOICE","evidence":["4장은 아마 객관식."]}],
                     "cautions":[],"questions":["4장이 객관식인지 확실한가요?"]}""".formatted(requestId, ch3, ch4);
        }
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @Import(AiTestSupport.class)
    class 기본_설정 extends ExchangeBase {

        @Test
        void 프롬프트는_3_2_파일을_그대로_쓰고_수동_지시와_요청_ID를_덧붙이며_개인정보_형태를_가린다() throws Exception {
            long id = note(MEMO);
            String[] issued = export(alice, id);
            String prompt = issued[1];
            assertThat(issued[0]).startsWith("DP-");
            assertThat(prompt).startsWith(read("prompts/memo-analysis.system.txt"))
                    .contains("범위 항목 목록(scopeItemId: 이름):\n" + ch3 + ": 3장\n" + ch4 + ": 4장")
                    .contains("과목: 자료구조")
                    .contains("3장은 서술형으로 꼭 나온다고 하심.")
                    .doesNotContain("010-1234-5678")
                    .contains("\"requestId\":\"" + issued[0] + "\"")
                    .contains("JSON 코드 블록 하나로만").contains("지어내지 않는다").contains("확실하지 않음(UNSURE)");
            assertThat(jdbc.queryForObject("select count(*) from exchange_requests", Integer.class)).isEqualTo(1);
        }

        @Test
        void 코드_블록으로_감싼_답을_가져오면_확인_전_분석_결과가_되고_일정과_범위_항목은_그대로다() throws Exception {
            long id = note(MEMO);
            String before = previewHash();
            String rid = export(alice, id)[0];
            paste(alice, id, "```json\n" + answer(rid) + "\n```").andExpect(status().isOk())
                    .andExpect(jsonPath("$.analysisStatus").value("ANALYZED"))
                    .andExpect(jsonPath("$.analysisMode").value("MY_AI"))
                    .andExpect(jsonPath("$.analysis.items[0].importance").value("HIGH"))
                    .andExpect(jsonPath("$.analysis.items[1].importance").value("UNSURE"))
                    .andExpect(jsonPath("$.analysis.items[0].needsEvidenceCheck").value(false));

            subjectView().andExpect(jsonPath("$.exam.scopeItems[0].importance").value("NORMAL"));
            assertThat(previewHash()).isEqualTo(before);

            // 확인하면 반영되고, 제안 그대로인 값의 출처는 내 AI
            call(alice, post("/api/notes/" + id + "/confirm"),
                    "{\"items\":[{\"scopeItemId\":%d,\"importance\":\"HIGH\"}],\"newItems\":[{\"name\":\"6장\",\"importance\":\"NORMAL\",\"fromAnalysis\":false}]}"
                            .formatted(ch3)).andExpect(status().isOk());
            subjectView().andExpect(jsonPath("$.exam.scopeItems[0].importance").value("HIGH"))
                    .andExpect(jsonPath("$.exam.scopeItems[0].source").value("MY_AI"))
                    .andExpect(jsonPath("$.exam.scopeItems[2].source").value("MANUAL"));
        }

        @Test
        void 앞뒤_설명과_중괄호가_섞인_답에서도_JSON만_뽑는다() throws Exception {
            long id = note(MEMO);
            String rid = export(alice, id)[0];
            String text = "네, 분석했어요 {요약} 아래와 같습니다.\n" + answer(rid) + "\n도움이 되었길 바라요! {끝}";
            paste(alice, id, text).andExpect(status().isOk()).andExpect(jsonPath("$.analysis.items.length()").value(2));
        }

        @Test
        void JSON이_아니거나_끊긴_답은_다시_붙여_넣게_한다() throws Exception {
            long id = note(MEMO);
            String rid = export(alice, id)[0];
            paste(alice, id, "죄송해요, 메모를 분석할 수 없어요.").andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("PASTE_NO_JSON"));
            paste(alice, id, answer(rid).substring(0, 80)).andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("PASTE_BAD_JSON"));
            paste(alice, id, " ").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PASTE_EMPTY"));
        }

        @Test
        void 필드_누락_모르는_항목_ID_허용_밖_중요도는_어디가_왜_틀렸는지_알려_준다() throws Exception {
            long id = note(MEMO);
            String rid = export(alice, id)[0];
            paste(alice, id, "{\"requestId\":\"" + rid + "\",\"cautions\":[]}").andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("PASTE_INVALID"))
                    .andExpect(jsonPath("$.problems[0].path").value("items"));

            String bad = """
                    {"requestId":"%s","items":[
                      {"scopeItemId":99999,"importance":"HIGH","evidence":["3장은 서술형으로 꼭 나온다고 하심."]},
                      {"scopeItemId":%d,"importance":"VERY_HIGH","evidence":["4장은 아마 객관식."]},
                      {"scopeItemId":%d,"evidence":["4장은 아마 객관식."]}]}""".formatted(rid, ch3, ch4);
            paste(alice, id, bad).andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.problems[0].path").value("items[0].scopeItemId"))
                    .andExpect(jsonPath("$.problems[0].message").value(org.hamcrest.Matchers.containsString("99999")))
                    .andExpect(jsonPath("$.problems[1].path").value("items[1].importance"))
                    .andExpect(jsonPath("$.problems[1].message").value(org.hamcrest.Matchers.containsString("VERY_HIGH")))
                    .andExpect(jsonPath("$.problems[2].path").value("items[2].importance"));
            // 실패한 시도는 요청 ID를 닫지 않는다: 고쳐서 다시 붙여 넣을 수 있다
            paste(alice, id, answer(rid)).andExpect(status().isOk());
        }

        @Test
        void 매우_긴_문자열은_거절한다() throws Exception {
            long id = note(MEMO);
            String rid = export(alice, id)[0];
            String longName = "가".repeat(5000);
            paste(alice, id, """
                    {"requestId":"%s","items":[{"scopeItemId":null,"newName":"%s","importance":"HIGH","evidence":["3장은 서술형으로 꼭 나온다고 하심."]}]}"""
                    .formatted(rid, longName)).andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.problems[0].path").value("items[0].newName"));
            paste(alice, id, "x".repeat(20_001)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PASTE_TOO_LONG"));
        }

        @Test
        void 근거_문장이_메모에_없으면_버리지_않고_근거_확인_필요로_표시한다() throws Exception {
            long id = note(MEMO);
            String rid = export(alice, id)[0];
            paste(alice, id, """
                    {"requestId":"%s","items":[
                      {"scopeItemId":%d,"importance":"HIGH","examFormat":null,"evidence":["교수님이 3장을 매우 강조하셨다"]},
                      {"scopeItemId":null,"newName":"5장","importance":"HIGH","examFormat":null,"evidence":["5장도 나온다"]}],
                     "cautions":[{"text":"오픈북","evidence":["오픈북이라고 하심"]}]}""".formatted(rid, ch3))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.analysis.items[0].needsEvidenceCheck").value(true))
                    .andExpect(jsonPath("$.analysis.items[1].newName").value("5장"))
                    .andExpect(jsonPath("$.analysis.items[1].needsEvidenceCheck").value(true))
                    .andExpect(jsonPath("$.analysis.cautions[0].needsEvidenceCheck").value(true));
        }

        @Test
        void 요청_ID가_틀리거나_남의_것이거나_다른_메모거나_만료되거나_이미_썼거나_메모가_바뀌면_거절한다() throws Exception {
            long id = note(MEMO);
            long other = note("4장은 증명 문제가 나온다.");
            String rid = export(alice, id)[0];

            paste(alice, id, answer("DP-000000000000")).andExpect(jsonPath("$.code").value("EXCHANGE_NOT_FOUND"));
            paste(alice, id, answer(rid).replace("\"requestId\":\"" + rid + "\",", ""))
                    .andExpect(jsonPath("$.problems[0].path").value("requestId"));
            paste(alice, other, answer(rid)).andExpect(jsonPath("$.code").value("EXCHANGE_OTHER_TARGET"));

            // 남의 요청 ID: 본인 메모에 붙여도 "없음"과 같다. 남의 메모에는 가져올 수 없다(404)
            long bobSubject = id(call(bob, post("/api/subjects"), """
                    {"name":"선형대수","examFormat":"MIXED","difficulty":3,"studyAmount":3,
                     "exam":{"date":"%s","time":null,"scope":"1장","weight":"NORMAL","scopeItems":[{"name":"1장","importance":"NORMAL"}]}}"""
                    .formatted(NoteApiTest.EXAM)).andReturn().getResponse().getContentAsString(), "$.id");
            long bobNote = id(call(bob, post("/api/subjects/" + bobSubject + "/notes"), json("1장 중요"))
                    .andReturn().getResponse().getContentAsString(), "$.id");
            paste(bob, bobNote, answer(rid)).andExpect(jsonPath("$.code").value("EXCHANGE_NOT_FOUND"));
            paste(bob, id, answer(rid)).andExpect(status().isNotFound());
            call(bob, post("/api/notes/" + id + "/exchange")).andExpect(status().isNotFound());

            // 메모가 바뀌면 다시 복사
            String rid2 = export(alice, other)[0];
            call(alice, put("/api/notes/" + other), json("4장은 증명 문제가 꼭 나온다.")).andExpect(status().isOk());
            paste(alice, other, answer(rid2)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EXCHANGE_STALE"));

            // 성공은 한 번만
            paste(alice, id, answer(rid)).andExpect(status().isOk());
            paste(alice, id, answer(rid)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EXCHANGE_USED"));

            // 만료(설정 60분)
            String rid3 = export(alice, id)[0];
            clock.plus(Duration.ofMinutes(61));
            paste(alice, id, answer(rid3)).andExpect(status().isGone()).andExpect(jsonPath("$.code").value("EXCHANGE_EXPIRED"));
        }

        @Test
        void 서비스_AI를_부르지_않아_한도와_예산에_포함되지_않고_원문을_로그에_남기지_않는다(CapturedOutput output) throws Exception {
            long id = note(MEMO);
            String[] issued = export(alice, id);
            paste(alice, id, "```json\n" + answer(issued[0]) + "\n```").andExpect(status().isOk());
            paste(alice, id, "{\"requestId\":\"" + issued[0] + "\",\"secret\":\"붙여넣은원문\"}");

            assertThat(gemini.requests).isEmpty();
            assertThat(jdbc.queryForObject("select count(*) from ai_usage_logs", Integer.class)).isZero();
            call(alice, org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/ai/status"))
                    .andExpect(jsonPath("$.usage[0].used").value(0));
            assertThat(output.getAll()).doesNotContain("서술형으로 꼭").doesNotContain("붙여넣은원문").doesNotContain("[답하는 방법");
        }

        @Test
        void 서비스_AI_분석은_예전처럼_틀린_항목만_버린다() throws Exception {
            long id = note(MEMO);
            gemini.responses.add("""
                    {"items":[{"scopeItemId":%d,"importance":"HIGH","examFormat":"ORAL","evidence":["3장은 서술형으로 꼭 나온다고 하심."]},
                              {"scopeItemId":%d,"importance":"VERY_HIGH","evidence":["4장은 아마 객관식."]}]}""".formatted(ch3, ch4));
            analyze(alice, id, "AI").andExpect(status().isOk())
                    .andExpect(jsonPath("$.analysis.items.length()").value(1))
                    .andExpect(jsonPath("$.analysis.items[0].examFormat").doesNotExist());
            analyze(alice, id, "MY_AI").andExpect(status().isBadRequest());
        }

        static String read(String path) throws Exception {
            return new String(new ClassPathResource(path).getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        }
    }

    @Nested
    @SpringBootTest(properties = "ddaypen.exchange.per-minute=3")
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @Import(AiTestSupport.class)
    class 분당_제한 extends ExchangeBase {

        @Test
        void 사용자당_분당_요청_수를_넘으면_잠시_막고_1분_뒤_풀린다() throws Exception {
            long id = note(MEMO);
            String rid = export(alice, id)[0];
            paste(alice, id, "글");
            paste(alice, id, "글");
            paste(alice, id, answer(rid)).andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.code").value("EXCHANGE_RATE_LIMIT"));
            call(alice, post("/api/notes/" + id + "/exchange")).andExpect(status().isTooManyRequests()); // 내보내기도 함께 센다
            clock.plus(Duration.ofSeconds(61));
            paste(alice, id, answer(rid)).andExpect(status().isOk());
        }
    }
}
