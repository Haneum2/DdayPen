package com.ddaypen.schedule;

import com.ddaypen.ai.AiFeature;
import com.ddaypen.ai.AiGateway;
import com.ddaypen.ai.AiProvider;
import com.ddaypen.common.ApiException;
import com.ddaypen.exchange.PastedJson;
import com.ddaypen.note.MemoAnalysis;
import com.ddaypen.note.PromptTemplates;
import com.ddaypen.subject.Importance;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 일정 문구(PRD 섹션 9 단계 B). 규칙 엔진이 정한 항목마다 AI가 학습 내용 문구(detail)와 배치 이유(reason)를 붙인다.
 * AI는 날짜·시간·개수를 바꿀 수 없다: 응답이 하나라도 어긋나면 그 응답 전체를 버리고 한 번 다시 부르며,
 * 그래도 안 되거나 AI를 못 쓰면(한도·꺼짐·실패) 규칙 문구를 그대로 쓴다. 이 클래스는 예외를 밖으로 던지지 않는다.
 */
@Component
public class TaskPhraser {

    static final int MAX_DETAIL = 60;
    static final int MAX_REASON = 100;
    static final long MAX_OUTPUT_TOKENS = 8192;

    /**
     * AI에 보내는 항목 하나. examFormat은 사용자가 확인한 메모 분석의 출제 형태(없으면 null).
     * changed: 재조정 때 변경 전에 같은 날 같은 내용이 없었으면 true(새로 오거나 옮겨짐), 그대로면 false, 처음 만들 때는 null
     */
    public record Line(String id, LocalDate date, long dday, long subjectId, String subject, TaskKind kind,
            String title, int minutes, Importance importance, MemoAnalysis.Format examFormat, Boolean changed) {
    }

    public record Phrase(String detail, String reason) {
    }

    /** source: AI 또는 RULE. RULE이면 fallbackCode에 이유(AI_DAILY_LIMIT, AI_UNAVAILABLE, AI_BAD_OUTPUT 등) */
    public record Outcome(String source, String fallbackCode, Map<String, Phrase> phrases) {

        static Outcome rule(String code) {
            return new Outcome("RULE", code, Map.of());
        }

        boolean ai() {
            return "AI".equals(source);
        }
    }

    private final AiGateway gateway;
    private final PromptTemplates prompts;
    private final ObjectMapper json;
    private final int maxTasks;

    public TaskPhraser(AiGateway gateway, PromptTemplates prompts, ObjectMapper json,
            @Value("${ddaypen.ai.phrasing.max-tasks:60}") int maxTasks) {
        this.gateway = gateway;
        this.prompts = prompts;
        this.json = json;
        this.maxTasks = maxTasks;
    }

    int maxTasks() {
        return maxTasks;
    }

    /** context: 재조정 사유 문장(Revisions.Change.text). 처음 만들 때는 빈 목록 */
    public Outcome phrase(Long userId, List<Line> lines, List<String> context) {
        if (lines.isEmpty()) {
            return Outcome.rule(null);
        }
        AiProvider.Request request = new AiProvider.Request(prompts.phrasingSystem(), userPrompt(lines, context),
                MAX_OUTPUT_TOKENS, true);
        for (int attempt = 0; attempt < 2; attempt++) { // 형식·검증 실패면 1회 재시도
            String text;
            try {
                text = gateway.call(userId, AiFeature.TASK_PHRASING, request).text();
            } catch (ApiException e) { // 한도·꺼짐·공급자 실패: 일정은 규칙 문구로 그대로 만든다
                return Outcome.rule(e.getCode());
            }
            Optional<Map<String, Phrase>> parsed = parse(text, lines);
            if (parsed.isPresent()) {
                return new Outcome("AI", null, parsed.get());
            }
        }
        return Outcome.rule("AI_BAD_OUTPUT");
    }

    String userPrompt(List<Line> lines, List<String> context) {
        List<Map<String, Object>> rows = lines.stream().map(l -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", l.id());
            row.put("date", l.date().toString());
            row.put("dday", "D-" + l.dday());
            row.put("subject", l.subject());
            row.put("kind", l.kind().name());
            row.put("title", l.title());
            row.put("minutes", l.minutes());
            row.put("importance", l.importance() == null ? null : l.importance().name());
            row.put("examFormat", l.examFormat() == null ? null : l.examFormat().name());
            if (l.changed() != null) {
                row.put("changed", l.changed());
            }
            return row;
        }).toList();
        Map<String, String> values = new LinkedHashMap<>();
        values.put("count", String.valueOf(lines.size()));
        // 사유는 서버가 만든 규칙 문장이다(과목명이 들어가므로 tasks처럼 뒤쪽에 넣는다)
        values.put("context", context.isEmpty() ? "없음(처음 만드는 일정)" : "재조정 · " + String.join(" · ", context));
        values.put("tasks", json.writeValueAsString(Map.of("tasks", rows))); // 마지막에 넣어 과목명 안의 {{...}}가 다시 바뀌지 않게
        return prompts.phrasingUser(values);
    }

    /** 하나라도 어긋나면 empty(응답 전체를 버린다): 개수·모르는 id·중복·날짜/시간/과목 변경·빈 값·너무 긴 값 */
    Optional<Map<String, Phrase>> parse(String text, List<Line> lines) {
        Optional<JsonNode> root = PastedJson.extract(json, text);
        if (root.isEmpty() || !root.get().path("tasks").isArray() || root.get().path("tasks").size() != lines.size()) {
            return Optional.empty();
        }
        Map<String, Line> byId = new HashMap<>();
        lines.forEach(l -> byId.put(l.id(), l));
        Set<String> seen = new HashSet<>();
        Map<String, Phrase> out = new LinkedHashMap<>();
        for (JsonNode node : root.get().path("tasks")) {
            String id = node.path("id").asString("");
            Line line = byId.get(id);
            if (line == null || !seen.add(id) || changed(node, line)) {
                return Optional.empty();
            }
            String detail = clean(node.path("detail").asString(""));
            String reason = clean(node.path("reason").asString(""));
            if (detail.isEmpty() || reason.isEmpty() || detail.length() > MAX_DETAIL || reason.length() > MAX_REASON) {
                return Optional.empty();
            }
            out.put(id, new Phrase(detail, reason));
        }
        return Optional.of(out);
    }

    /** AI가 날짜·시간·과목·종류를 함께 적었다면 보낸 값과 같아야 한다 */
    private static boolean changed(JsonNode node, Line line) {
        return differs(node, "date", line.date().toString())
                || (node.has("minutes") && (!node.get("minutes").canConvertToInt() || node.get("minutes").asInt() != line.minutes()))
                || differs(node, "subject", line.subject())
                || (node.has("subjectId") && node.get("subjectId").asLong(-1) != line.subjectId())
                || differs(node, "kind", line.kind().name());
    }

    private static boolean differs(JsonNode node, String field, String expected) {
        return node.has(field) && !expected.equals(node.get(field).asString(""));
    }

    /** 줄바꿈·제어 문자를 공백으로 바꾸고 앞뒤 공백을 지운다(한 줄 문구) */
    private static String clean(String s) {
        return s.replaceAll("\\p{Cntrl}+", " ").strip();
    }
}
