package com.ddaypen.note;

import com.ddaypen.subject.Importance;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * AI 없이 메모를 분석하는 규칙(순수 계산, DB·AI 없음).
 * 메모 문장에 범위 항목 이름이 실제로 나올 때만 그 항목과 연결하고, 메모에 없는 항목·출제 형태는 만들지 않는다.
 * 같은 문장의 표현으로 중요도를 정한다: 제외 표현 → 확실하지 않음, 강조 표현 → 높음, 추측 표현 → 확실하지 않음, 그 외 → 보통.
 */
public final class RuleMemoAnalyzer {

    public record Item(Long id, String name) {
    }

    /** 표현 사전(ddaypen.memo-rules.*). 띄어쓰기는 무시하고 비교한다. formats: 출제 형태별 표현 */
    public record Dictionary(List<String> emphasis, List<String> exclusion, List<String> uncertain,
            Map<MemoAnalysis.Format, List<String>> formats) {

        public Dictionary(List<String> emphasis, List<String> exclusion, List<String> uncertain) {
            this(emphasis, exclusion, uncertain, Map.of());
        }
    }

    /**
     * examFormat: 같은 문장에 출제 형태 표현이 하나뿐이면 그 형태, 여러 개면 확실하지 않음, 없으면 null.
     * note: 사용자가 직접 봐야 하는 이유(없으면 null)
     */
    public record Finding(Long scopeItemId, String name, Importance importance, MemoAnalysis.Format examFormat,
            List<String> evidence, String note) {
    }

    /** unlinked: 강조 표현이 있지만 범위 항목 이름이 없는 문장(항목을 만들지 않고 보여 주기만 한다) */
    public record Result(List<Finding> findings, List<String> unlinked) {
    }

    static final int MAX_EVIDENCE = 3;
    static final String EXCLUDED_NOTE = "시험에서 빠질 수 있다는 말이 있어요. 직접 확인해 주세요.";
    static final String UNCERTAIN_NOTE = "말이 확실하지 않아요. 직접 확인해 주세요.";

    private RuleMemoAnalyzer() {
    }

    public static Result analyze(String memo, List<Item> items, Dictionary dict) {
        Map<Item, List<String>> evidence = new LinkedHashMap<>();
        Map<Item, Set<Signal>> signals = new LinkedHashMap<>();
        Map<Item, Set<MemoAnalysis.Format>> formats = new LinkedHashMap<>();
        List<String> unlinked = new ArrayList<>();

        for (String sentence : sentences(memo)) {
            String flat = flat(sentence);
            Signal signal = has(flat, dict.exclusion()) ? Signal.EXCLUDED
                    : has(flat, dict.emphasis()) ? Signal.EMPHASIS
                    : has(flat, dict.uncertain()) ? Signal.UNCERTAIN
                    : Signal.NONE;
            boolean linked = false;
            for (Item item : items) {
                if (mentions(flat, flat(item.name()))) {
                    linked = true;
                    List<String> ev = evidence.computeIfAbsent(item, k -> new ArrayList<>());
                    if (ev.size() < MAX_EVIDENCE && !ev.contains(sentence)) {
                        ev.add(sentence);
                    }
                    signals.computeIfAbsent(item, k -> new LinkedHashSet<>()).add(signal);
                    Set<MemoAnalysis.Format> fs = formats.computeIfAbsent(item, k -> new LinkedHashSet<>());
                    dict.formats().forEach((format, words) -> {
                        if (has(flat, words)) {
                            fs.add(format);
                        }
                    });
                }
            }
            if (!linked && signal == Signal.EMPHASIS) {
                unlinked.add(sentence);
            }
        }

        List<Finding> findings = new ArrayList<>();
        for (Item item : items) { // 범위 순서대로
            if (!evidence.containsKey(item)) {
                continue; // 메모에 이름이 없는 항목은 건드리지 않는다
            }
            Set<Signal> s = signals.get(item);
            Importance importance;
            String note = null;
            if (s.contains(Signal.EXCLUDED)) {
                importance = Importance.UNSURE;
                note = EXCLUDED_NOTE;
            } else if (s.contains(Signal.EMPHASIS)) {
                importance = Importance.HIGH;
            } else if (s.contains(Signal.UNCERTAIN)) {
                importance = Importance.UNSURE;
                note = UNCERTAIN_NOTE;
            } else {
                importance = Importance.NORMAL;
            }
            Set<MemoAnalysis.Format> fs = formats.get(item);
            MemoAnalysis.Format format = fs.isEmpty() ? null : fs.size() == 1 ? fs.iterator().next() : MemoAnalysis.Format.UNSURE;
            findings.add(new Finding(item.id(), item.name(), importance, format, List.copyOf(evidence.get(item)), note));
        }
        return new Result(findings, unlinked);
    }

    private enum Signal {
        EXCLUDED,
        EMPHASIS,
        UNCERTAIN,
        NONE
    }

    /** 줄바꿈과 문장 부호(. ! ? 。) 뒤에서 나눈다 */
    static List<String> sentences(String memo) {
        List<String> out = new ArrayList<>();
        for (String s : memo.split("(?<=[.!?。])\\s+|\\n+")) {
            if (!s.isBlank()) {
                out.add(s.trim());
            }
        }
        return out;
    }

    /** 띄어쓰기를 지우고 소문자로: "3 장"·"3장", "B-tree"·"b-tree"를 같게 본다 */
    static String flat(String s) {
        return s.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    private static boolean has(String flatSentence, List<String> words) {
        if (words == null) {
            return false;
        }
        for (String w : words) {
            String fw = flat(w);
            if (!fw.isEmpty() && flatSentence.contains(fw)) {
                return true;
            }
        }
        return false;
    }

    /** 이름이 그대로 나오는지. 숫자로 시작·끝나는 이름은 앞뒤가 숫자가 아니어야 한다("3장"이 "13장"에 붙지 않게) */
    static boolean mentions(String flatSentence, String flatName) {
        if (flatName.length() < 2) {
            return false; // 한 글자 이름은 너무 흔해서 연결하지 않는다
        }
        int from = 0;
        while (true) {
            int at = flatSentence.indexOf(flatName, from);
            if (at < 0) {
                return false;
            }
            int end = at + flatName.length();
            boolean leftOk = !Character.isDigit(flatName.charAt(0)) || at == 0 || !Character.isDigit(flatSentence.charAt(at - 1));
            boolean rightOk = !Character.isDigit(flatName.charAt(flatName.length() - 1)) || end == flatSentence.length()
                    || !Character.isDigit(flatSentence.charAt(end));
            if (leftOk && rightOk) {
                return true;
            }
            from = at + 1;
        }
    }
}
