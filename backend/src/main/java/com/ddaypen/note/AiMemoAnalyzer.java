package com.ddaypen.note;

import com.ddaypen.ai.AiFeature;
import com.ddaypen.ai.AiGateway;
import com.ddaypen.ai.AiProvider;
import com.ddaypen.ai.PiiMasker;
import com.ddaypen.common.ApiException;
import com.ddaypen.note.MemoAnalysis.Caution;
import com.ddaypen.note.MemoAnalysis.Format;
import com.ddaypen.note.RuleMemoAnalyzer.Item;
import com.ddaypen.subject.Importance;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * AI 메모 분석(PRD 섹션 9 단계 A). 프롬프트는 resources/prompts의 파일에 있다.
 * 서버가 결과를 검증한다: JSON 형식이 틀리면 한 번 더 부르고, 그래도 틀리면 기존 값을 그대로 두고 안내한다.
 * 형식은 맞아도 메모에 없는 근거·목록에 없는 항목 번호·근거에 없는 새 항목 이름·목록 밖 출제 형태는 버린다(AI가 지어낸 내용을 받지 않는다).
 */
@Component
public class AiMemoAnalyzer {

    static final long MAX_OUTPUT_TOKENS = 4096;
    static final int MAX_TEXT = 200;
    static final int MAX_EVIDENCE = 3;
    static final int MAX_CAUTIONS = 10;
    static final int MAX_QUESTIONS = 5;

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

    /** JSON 형식이 틀리면 empty(재시도 대상). 형식이 맞으면 검증을 통과한 것만 남긴다 */
    Optional<MemoAnalysis> parse(String text, Input input) {
        if (text == null) {
            return Optional.empty();
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return Optional.empty();
        }
        JsonNode root;
        try {
            root = json.readTree(text.substring(start, end + 1));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
        JsonNode items = root.get("items");
        JsonNode cautions = root.get("cautions");
        JsonNode questions = root.get("questions");
        if (items == null || !items.isArray() || (cautions != null && !cautions.isNull() && !cautions.isArray())
                || (questions != null && !questions.isNull() && !questions.isArray())) {
            return Optional.empty();
        }

        // 근거는 보낸 내용(가린 메모) 또는 원문 메모에 그대로 있어야 한다
        Evidence evidence = new Evidence(input.memo());
        List<MemoAnalysis.Item> outItems = new ArrayList<>();
        for (JsonNode node : items) {
            List<String> ev = evidence.valid(node.path("evidence"));
            Importance importance = enumOf(Importance.class, node.path("importance").asString(""));
            if (ev.isEmpty() || importance == null) {
                continue; // 근거 없는 판단, 알 수 없는 중요도는 받지 않는다
            }
            Format format = node.path("examFormat").isNull() ? null : enumOf(Format.class, node.path("examFormat").asString(""));
            Optional<Item> known = matchKnown(node, input.items());
            if (known.isPresent()) {
                if (outItems.stream().noneMatch(i -> known.get().id().equals(i.scopeItemId()))) {
                    outItems.add(new MemoAnalysis.Item(known.get().id(), null, importance, format, ev, null));
                }
                continue;
            }
            String newName = node.path("newName").asString("").trim();
            String flatName = RuleMemoAnalyzer.flat(newName);
            boolean inEvidence = ev.stream().anyMatch(s -> RuleMemoAnalyzer.flat(s).contains(flatName));
            if (newName.isEmpty() || newName.length() > 50 || !inEvidence
                    || outItems.stream().anyMatch(i -> i.newName() != null && RuleMemoAnalyzer.flat(i.newName()).equals(flatName))) {
                continue; // 메모에 이름이 그대로 나온 새 항목만 받는다
            }
            outItems.add(new MemoAnalysis.Item(null, newName, importance, format, ev, null));
        }

        List<Caution> outCautions = new ArrayList<>();
        if (cautions != null) {
            for (JsonNode node : cautions) {
                String t = node.path("text").asString("").trim();
                List<String> ev = evidence.valid(node.path("evidence"));
                if (!t.isEmpty() && t.length() <= MAX_TEXT && !ev.isEmpty() && outCautions.size() < MAX_CAUTIONS) {
                    outCautions.add(new Caution(t, ev));
                }
            }
        }
        List<String> outQuestions = new ArrayList<>();
        if (questions != null) {
            for (JsonNode node : questions) {
                String q = node.asString("").trim();
                if (!q.isEmpty() && q.length() <= MAX_TEXT && outQuestions.size() < MAX_QUESTIONS) {
                    outQuestions.add(q);
                }
            }
        }
        return Optional.of(new MemoAnalysis(outItems, outCautions, outQuestions));
    }

    /** scopeItemId가 목록에 있거나, newName이 기존 항목 이름과 같으면 그 항목 */
    private static Optional<Item> matchKnown(JsonNode node, List<Item> items) {
        JsonNode id = node.path("scopeItemId");
        if (id.isNumber()) {
            long value = id.asLong();
            return items.stream().filter(i -> i.id() == value).findFirst();
        }
        String flatName = RuleMemoAnalyzer.flat(node.path("newName").asString(""));
        return items.stream().filter(i -> RuleMemoAnalyzer.flat(i.name()).equals(flatName)).findFirst();
    }

    private static <E extends Enum<E>> E enumOf(Class<E> type, String value) {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static final class Evidence {

        private final String flatMemo;
        private final String flatMasked;

        Evidence(String memo) {
            this.flatMemo = RuleMemoAnalyzer.flat(memo);
            this.flatMasked = RuleMemoAnalyzer.flat(PiiMasker.mask(memo));
        }

        List<String> valid(JsonNode array) {
            List<String> out = new ArrayList<>();
            for (JsonNode e : array) {
                String sentence = e.asString("").trim();
                String flat = RuleMemoAnalyzer.flat(sentence);
                if (!flat.isEmpty() && (flatMemo.contains(flat) || flatMasked.contains(flat)) && out.size() < MAX_EVIDENCE
                        && !out.contains(sentence)) {
                    out.add(sentence);
                }
            }
            return out;
        }
    }
}
