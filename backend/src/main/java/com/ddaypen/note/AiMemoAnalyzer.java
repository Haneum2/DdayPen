package com.ddaypen.note;

import com.ddaypen.ai.AiFeature;
import com.ddaypen.ai.AiGateway;
import com.ddaypen.ai.AiProvider;
import com.ddaypen.common.ApiException;
import com.ddaypen.exchange.PastedJson;
import com.ddaypen.note.RuleMemoAnalyzer.Item;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * AI 메모 분석(PRD 섹션 9 단계 A). 프롬프트는 resources/prompts의 파일에 있다.
 * 서버가 결과를 검증한다: JSON 형식이 틀리면 한 번 더 부르고, 그래도 틀리면 기존 값을 그대로 두고 안내한다.
 * 형식은 맞아도 메모에 없는 근거·목록에 없는 항목 번호·근거에 없는 새 항목 이름·목록 밖 출제 형태는 버린다(AI가 지어낸 내용을 받지 않는다).
 * 검증은 "내 AI에 물어보기"와 같은 {@link MemoAnalysisValidator}를 쓴다(이쪽은 LENIENT).
 */
@Component
public class AiMemoAnalyzer {

    static final long MAX_OUTPUT_TOKENS = 4096;

    /** 실제로 보내는 내용: 과목·시험 형태·범위 항목·메모. 확인 화면 근거 비교에도 쓴다 */
    public record Input(String subject, String examFormat, List<Item> items, String memo) {
    }

    private final AiGateway gateway;
    private final PromptTemplates prompts;
    private final ObjectMapper json;

    public AiMemoAnalyzer(AiGateway gateway, PromptTemplates prompts, ObjectMapper json) {
        this.gateway = gateway;
        this.prompts = prompts;
        this.json = json;
    }

    public MemoAnalysis analyze(Long userId, Input input) {
        AiProvider.Request request = new AiProvider.Request(prompts.memoSystem(), userPrompt(input), MAX_OUTPUT_TOKENS, true);
        for (int attempt = 0; attempt < 2; attempt++) { // 형식 오류면 1회 재시도(CLAUDE.md)
            AiProvider.Result result = gateway.call(userId, AiFeature.MEMO_ANALYSIS, request);
            Optional<MemoAnalysis> parsed = parse(result.text(), input);
            if (parsed.isPresent()) {
                return parsed.get();
            }
        }
        throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_BAD_OUTPUT",
                "AI 분석 결과를 읽지 못했어요. 이전 분석과 범위 항목은 그대로예요. AI 없이 직접 정할 수 있어요.",
                Map.of("options", AiGateway.FAIL_OPTIONS));
    }

    String userPrompt(Input input) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("subject", input.subject());
        values.put("examFormat", input.examFormat());
        values.put("scopeItems", input.items().stream().map(i -> i.id() + ": " + i.name()).collect(Collectors.joining("\n")));
        values.put("memo", input.memo()); // 마지막에 넣어 메모 안의 {{...}}가 다시 바뀌지 않게
        return prompts.memoUser(values);
    }

    /** JSON 형식·구조가 틀리면 empty(재시도 대상). 맞으면 검증을 통과한 것만 남긴다 */
    Optional<MemoAnalysis> parse(String text, Input input) {
        return PastedJson.extract(json, text)
                .map(root -> MemoAnalysisValidator.validate(root, input.items(), input.memo(), MemoAnalysisValidator.Mode.LENIENT))
                .filter(MemoAnalysisValidator.Result::ok)
                .map(MemoAnalysisValidator.Result::analysis);
    }
}
