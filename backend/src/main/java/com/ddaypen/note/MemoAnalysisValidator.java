package com.ddaypen.note;

import com.ddaypen.ai.PiiMasker;
import com.ddaypen.exchange.Problem;
import com.ddaypen.note.MemoAnalysis.Caution;
import com.ddaypen.note.MemoAnalysis.Format;
import com.ddaypen.note.RuleMemoAnalyzer.Item;
import com.ddaypen.subject.Importance;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import tools.jackson.databind.JsonNode;

/**
 * 메모 분석 JSON 검증기. 서비스 AI와 "내 AI에 물어보기"가 함께 쓰는 순수 계산이다.
 * <ul>
 * <li>LENIENT(서비스 AI): 틀린 항목은 조용히 버린다. 구조 자체가 틀렸을 때만 problems를 돌려주고, 그러면 재시도한다.
 * <li>STRICT(내 AI, 사람이 붙여 넣은 값): 틀린 곳을 모두 problems로 알려 다시 붙여 넣게 한다.
 * 근거 문장이 메모에 없으면 버리지 않고 needsEvidenceCheck("근거 확인 필요")로 표시한다.
 * </ul>
 */
public final class MemoAnalysisValidator {

    public enum Mode {
        LENIENT,
        STRICT
    }

    /** problems가 비어 있을 때만 analysis를 쓸 수 있다 */
    public record Result(MemoAnalysis analysis, List<Problem> problems) {

        public boolean ok() {
            return problems.isEmpty();
        }
    }

    static final int MAX_ITEMS = 30;
    static final int MAX_NAME = 50;
    static final int MAX_TEXT = 200;
    static final int MAX_EVIDENCE_TEXT = 300;
    static final int MAX_EVIDENCE = 3;
    static final int MAX_CAUTIONS = 10;
    static final int MAX_QUESTIONS = 5;

    private MemoAnalysisValidator() {
    }

    public static Result validate(JsonNode root, List<Item> known, String memo, Mode mode) {
        boolean strict = mode == Mode.STRICT;
        if (root == null || !root.isObject()) {
            return fail(new Problem("(전체)", "JSON 객체({ ... })가 아니에요."));
        }
        JsonNode items = root.get("items");
        JsonNode cautions = root.get("cautions");
        JsonNode questions = root.get("questions");
        List<Problem> problems = new ArrayList<>();
        if (items == null || !items.isArray()) {
            problems.add(new Problem("items", "items 배열이 없어요."));
        }
        if (cautions != null && !cautions.isNull() && !cautions.isArray()) {
            problems.add(new Problem("cautions", "배열이어야 해요."));
        }
        if (questions != null && !questions.isNull() && !questions.isArray()) {
            problems.add(new Problem("questions", "배열이어야 해요."));
        }
        if (!problems.isEmpty()) {
            return new Result(null, problems);
        }
        if (strict && items.size() > MAX_ITEMS) {
            return fail(new Problem("items", "항목이 너무 많아요(" + MAX_ITEMS + "개까지)."));
        }

        Evidence evidence = new Evidence(memo, strict);
        List<MemoAnalysis.Item> outItems = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            MemoAnalysis.Item item = item(items.get(i), "items[" + i + "]", known, evidence, strict, problems);
            if (item == null || outItems.stream().anyMatch(o -> sameTarget(o, item))) {
                continue; // 같은 항목이 두 번 나오면 처음 것만
            }
            outItems.add(item);
        }

        List<Caution> outCautions = new ArrayList<>();
        for (int c = 0; cautions != null && c < cautions.size(); c++) {
            String at = "cautions[" + c + "]";
            int before = problems.size();
            JsonNode node = cautions.get(c);
            String text = node.isObject() ? text(node, "text").trim() : "";
            if (text.isEmpty()) {
                problems.add(new Problem(at + ".text", "주의사항 내용이 없어요."));
            } else if (text.length() > MAX_TEXT) {
                problems.add(new Problem(at + ".text", "너무 길어요(" + MAX_TEXT + "자까지)."));
            }
            Evidence.Checked ev = evidence.check(node.get("evidence"), at + ".evidence", problems);
            if (problems.size() == before && !ev.kept().isEmpty() && outCautions.size() < MAX_CAUTIONS) {
                outCautions.add(new Caution(text, ev.kept(), ev.unverified()));
            }
        }

        List<String> outQuestions = new ArrayList<>();
        for (int q = 0; questions != null && q < questions.size(); q++) {
            JsonNode node = questions.get(q);
            String s = node.isString() ? node.asString().trim() : "";
            if (s.isEmpty() || s.length() > MAX_TEXT) {
                problems.add(new Problem("questions[" + q + "]", "1~" + MAX_TEXT + "자 글이어야 해요."));
            } else if (outQuestions.size() < MAX_QUESTIONS) {
                outQuestions.add(s);
            }
        }

        if (strict && !problems.isEmpty()) {
            return new Result(null, problems);
        }
        return new Result(new MemoAnalysis(outItems, outCautions, outQuestions), List.of());
    }

    /** 문제가 있으면 problems에 더하고 null(LENIENT는 그 항목만 버리고 넘어간다) */
    private static MemoAnalysis.Item item(JsonNode node, String at, List<Item> known, Evidence evidence, boolean strict,
            List<Problem> problems) {
        if (!node.isObject()) {
            problems.add(new Problem(at, "객체가 아니에요."));
            return null;
        }
        int before = problems.size();
        JsonNode imp = node.get("importance");
        Importance importance = enumOf(Importance.class, imp);
        if (importance == null) {
            problems.add(new Problem(at + ".importance", imp == null || imp.isNull() ? "중요도가 없어요."
                    : "허용되지 않는 값 " + shown(imp) + " (" + allowed(Importance.values()) + " 중 하나)"));
        }
        JsonNode f = node.get("examFormat");
        Format format = f == null || f.isNull() ? null : enumOf(Format.class, f);
        if (format == null && f != null && !f.isNull() && strict) { // 서비스 AI: 목록 밖 형태는 형태만 버린다
            problems.add(new Problem(at + ".examFormat",
                    "허용되지 않는 값 " + shown(f) + " (" + allowed(Format.values()) + " 또는 null)"));
        }
        Evidence.Checked ev = evidence.check(node.get("evidence"), at + ".evidence", problems);

        Optional<Item> target = Optional.empty();
        String newName = null;
        JsonNode id = node.get("scopeItemId");
        if (id != null && !id.isNull()) {
            long value = id.isIntegralNumber() ? id.asLong() : Long.MIN_VALUE;
            target = known.stream().filter(k -> k.id() == value).findFirst();
            if (target.isEmpty()) {
                problems.add(new Problem(at + ".scopeItemId",
                        "알 수 없는 항목 ID " + shown(id) + " (프롬프트의 범위 항목 목록에 있는 ID만 쓸 수 있어요)"));
            }
        } else {
            newName = text(node, "newName").trim();
            String flatName = RuleMemoAnalyzer.flat(newName);
            if (newName.isEmpty()) {
                problems.add(new Problem(at, "scopeItemId나 newName 중 하나가 필요해요."));
            } else if (newName.length() > MAX_NAME) {
                problems.add(new Problem(at + ".newName", "너무 길어요(" + MAX_NAME + "자까지)."));
            } else {
                target = known.stream().filter(k -> RuleMemoAnalyzer.flat(k.name()).equals(flatName)).findFirst();
            }
        }
        if (problems.size() > before || ev.kept().isEmpty()) {
            return null;
        }
        if (target.isPresent()) {
            return new MemoAnalysis.Item(target.get().id(), null, importance, format, ev.kept(), null, ev.unverified());
        }
        String flatName = RuleMemoAnalyzer.flat(newName);
        boolean named = ev.kept().stream().anyMatch(s -> RuleMemoAnalyzer.flat(s).contains(flatName) && evidence.inMemo(s));
        if (!named && !strict) {
            return null; // 서비스 AI: 메모에 이름이 그대로 나온 새 항목만 받는다
        }
        return new MemoAnalysis.Item(null, newName, importance, format, ev.kept(), null, !named);
    }

    private static boolean sameTarget(MemoAnalysis.Item a, MemoAnalysis.Item b) {
        return a.scopeItemId() != null ? a.scopeItemId().equals(b.scopeItemId())
                : b.newName() != null && RuleMemoAnalyzer.flat(a.newName()).equals(RuleMemoAnalyzer.flat(b.newName()));
    }

    private static Result fail(Problem problem) {
        return new Result(null, List.of(problem));
    }

    /** 근거 문장은 보낸 내용(가린 메모) 또는 원문 메모에 그대로 있어야 한다 */
    private static final class Evidence {

        record Checked(List<String> kept, boolean unverified) {
        }

        private final String flatMemo;
        private final String flatMasked;
        private final boolean strict;

        Evidence(String memo, boolean strict) {
            this.flatMemo = RuleMemoAnalyzer.flat(memo);
            this.flatMasked = RuleMemoAnalyzer.flat(PiiMasker.mask(memo));
            this.strict = strict;
        }

        boolean inMemo(String sentence) {
            String flat = RuleMemoAnalyzer.flat(sentence);
            return !flat.isEmpty() && (flatMemo.contains(flat) || flatMasked.contains(flat));
        }

        /** LENIENT: 메모에 없는 문장은 버린다. STRICT: 남기고 unverified로 표시한다 */
        Checked check(JsonNode array, String at, List<Problem> problems) {
            if (array == null || !array.isArray() || array.isEmpty()) {
                problems.add(new Problem(at, "근거 문장 배열이 필요해요(메모 문장을 그대로)."));
                return new Checked(List.of(), false);
            }
            List<String> kept = new ArrayList<>();
            boolean unverified = false;
            for (int n = 0; n < array.size(); n++) {
                JsonNode e = array.get(n);
                String sentence = e.isString() ? e.asString().trim() : "";
                if (sentence.isEmpty() || sentence.length() > MAX_EVIDENCE_TEXT) {
                    problems.add(new Problem(at + "[" + n + "]", "1~" + MAX_EVIDENCE_TEXT + "자 글이어야 해요."));
                    continue;
                }
                boolean found = inMemo(sentence);
                if (!found && !strict) {
                    continue;
                }
                unverified |= !found;
                if (kept.size() < MAX_EVIDENCE && !kept.contains(sentence)) {
                    kept.add(sentence);
                }
            }
            return new Checked(kept, unverified);
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return v != null && v.isString() ? v.asString() : "";
    }

    /** 오류 안내에 보여 줄 값(짧게). 화면은 글자로만 출력한다(React 기본 이스케이프) */
    private static String shown(JsonNode v) {
        String s = v.isString() ? "\"" + v.asString() + "\"" : v.toString();
        return s.length() > 40 ? s.substring(0, 40) + "…" : s;
    }

    private static String allowed(Enum<?>[] values) {
        return String.join(", ", Arrays.stream(values).map(Enum::name).toList());
    }

    private static <E extends Enum<E>> E enumOf(Class<E> type, JsonNode value) {
        if (value == null || !value.isString()) {
            return null;
        }
        try {
            return Enum.valueOf(type, value.asString());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
