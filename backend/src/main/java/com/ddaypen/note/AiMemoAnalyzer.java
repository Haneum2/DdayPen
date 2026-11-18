package com.ddaypen.note;

import com.ddaypen.ai.AiFeature;
import com.ddaypen.ai.AiGateway;
import com.ddaypen.ai.AiProvider;
import com.ddaypen.ai.PiiMasker;
import com.ddaypen.common.ApiException;
import com.ddaypen.note.RuleMemoAnalyzer.Finding;
import com.ddaypen.note.RuleMemoAnalyzer.Item;
import com.ddaypen.subject.Importance;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * AI 메모 분석(F5의 첫 형태). 결과는 규칙 분석과 같은 구조이고, 서버가 검증한다:
 * 목록에 없는 항목, 메모에 없는 근거 문장은 버린다(AI가 지어낸 내용을 받지 않는다). 형식이 틀리면 한 번 더 부른다.
 * 프롬프트는 3단계 본작업에서 다듬는다.
 */
@Component
public class AiMemoAnalyzer {

    static final long MAX_OUTPUT_TOKENS = 2048;
    static final String SYSTEM = """
            너는 학생의 시험 대비 메모를 정리하는 도우미다.
            규칙: 메모에 실제로 적힌 내용만 쓴다. 범위 항목 목록에 있는 항목만 고른다. 목록에 없는 항목이나 출제 형태를 지어내지 않는다.
            근거(evidence)는 메모의 문장을 고치지 말고 그대로 옮긴다. 강조가 분명하면 HIGH, 언급만 있으면 NORMAL, 모호하면 UNSURE.
            JSON만 출력한다.""";

    private final AiGateway gateway;
    private final ObjectMapper json;

    public AiMemoAnalyzer(AiGateway gateway, ObjectMapper json) {
        this.gateway = gateway;
        this.json = json;
    }

    public List<Finding> analyze(Long userId, String memo, List<Item> items) {
        AiProvider.Request request = new AiProvider.Request(SYSTEM, prompt(memo, items), MAX_OUTPUT_TOKENS);
        for (int attempt = 0; attempt < 2; attempt++) { // 형식 오류면 1회 재시도(CLAUDE.md)
            AiProvider.Result result = gateway.call(userId, AiFeature.MEMO_ANALYSIS, request);
            Optional<List<Finding>> parsed = parse(result.text(), memo, items);
            if (parsed.isPresent()) {
                return parsed.get();
            }
        }
        throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_BAD_OUTPUT", "AI 분석 결과를 읽지 못했어요. AI 없이 규칙으로 분석할 수 있어요.",
                Map.of("options", AiGateway.FAIL_OPTIONS));
    }

    static String prompt(String memo, List<Item> items) {
        StringBuilder sb = new StringBuilder("범위 항목:\n");
        items.forEach(i -> sb.append("- id=").append(i.id()).append(": ").append(i.name()).append('\n'));
        sb.append("\n메모:\n<<<\n").append(memo).append("\n>>>\n\n");
        sb.append("출력 형식: {\"items\":[{\"scopeItemId\":숫자,\"importance\":\"HIGH|NORMAL|UNSURE\",\"evidence\":[\"메모 문장\"]}]}\n");
        sb.append("메모에서 언급된 항목만 넣는다. 언급이 없으면 {\"items\":[]}.");
        return sb.toString();
    }

    /** 형식이 틀리면 empty. 형식은 맞지만 목록·메모에 없는 내용은 버린다 */
    Optional<List<Finding>> parse(String text, String memo, List<Item> items) {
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
        JsonNode array = root.get("items");
        if (array == null || !array.isArray()) {
            return Optional.empty();
        }
        // 근거는 보낸 내용(가린 메모) 또는 원문 메모에 있어야 한다
        String flatMemo = RuleMemoAnalyzer.flat(memo);
        String flatMasked = RuleMemoAnalyzer.flat(PiiMasker.mask(memo));
        List<Finding> out = new ArrayList<>();
        for (JsonNode node : array) {
            long id = node.path("scopeItemId").asLong(-1);
            Optional<Item> item = items.stream().filter(i -> i.id() == id).findFirst();
            Importance importance = importanceOf(node.path("importance").asString(""));
            if (item.isEmpty() || importance == null || out.stream().anyMatch(f -> f.scopeItemId() == id)) {
                continue;
            }
            List<String> evidence = new ArrayList<>();
            for (JsonNode e : node.path("evidence")) {
                String sentence = e.asString("").trim();
                String flat = RuleMemoAnalyzer.flat(sentence);
                if (!flat.isEmpty() && (flatMemo.contains(flat) || flatMasked.contains(flat)) && evidence.size() < 3) {
                    evidence.add(sentence);
                }
            }
            if (!evidence.isEmpty()) { // 근거 없는 판단은 받지 않는다
                out.add(new Finding(item.get().id(), item.get().name(), importance, evidence, null));
            }
        }
        return Optional.of(out);
    }

    private static Importance importanceOf(String s) {
        try {
            return Importance.valueOf(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
