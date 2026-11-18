package com.ddaypen.note;

import com.ddaypen.ai.PiiMasker;
import com.ddaypen.exchange.ExchangeTask;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * 메모 분석을 "내 AI에 물어보기"로 할 때의 작업 정의. 프롬프트는 서비스 AI와 같은 파일(memo-analysis.*.txt)을 쓰고,
 * 메모의 전화번호·이메일·주민번호 형태는 가린 뒤 넣는다. 검사는 같은 검증기를 STRICT로 쓴다.
 */
@Component
class MemoAnalysisTask implements ExchangeTask<AiMemoAnalyzer.Input, MemoAnalysis> {

    private final PromptTemplates prompts;
    private final AiMemoAnalyzer ai;

    MemoAnalysisTask(PromptTemplates prompts, AiMemoAnalyzer ai) {
        this.prompts = prompts;
        this.ai = ai;
    }

    @Override
    public String kind() {
        return "MEMO_ANALYSIS";
    }

    @Override
    public String prompt(AiMemoAnalyzer.Input input) {
        AiMemoAnalyzer.Input masked = new AiMemoAnalyzer.Input(input.subject(), input.examFormat(), input.items(),
                PiiMasker.mask(input.memo()));
        return prompts.memoSystem() + "\n\n" + ai.userPrompt(masked);
    }

    @Override
    public String fingerprint(AiMemoAnalyzer.Input input) {
        return NoteService.hash(NoteService.Mode.MY_AI, input);
    }

    @Override
    public Checked<MemoAnalysis> check(JsonNode root, AiMemoAnalyzer.Input input) {
        MemoAnalysisValidator.Result r = MemoAnalysisValidator.validate(root, input.items(), input.memo(),
                MemoAnalysisValidator.Mode.STRICT);
        return new Checked<>(r.analysis(), r.problems());
    }
}
