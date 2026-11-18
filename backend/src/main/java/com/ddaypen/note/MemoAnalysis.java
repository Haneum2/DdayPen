package com.ddaypen.note;

import com.ddaypen.subject.Importance;
import java.util.List;

/**
 * 메모 하나의 분석 결과(AI·규칙 공통 구조). 메모에 JSON으로 저장되고, 사용자가 확인하기 전에는 범위 항목·일정에 반영되지 않는다.
 *
 * @param items 범위 항목별 판단. 기존 항목은 scopeItemId, 메모에 나왔지만 목록에 없는 항목은 newName(AI만)
 * @param cautions 주의사항(근거 문장이 있는 것만)
 * @param questions 메모만으로는 모호해 사용자에게 묻는 말
 */
public record MemoAnalysis(List<Item> items, List<Caution> cautions, List<String> questions) {

    /** 출제 형태(고정 목록). 메모에 말이 없으면 null */
    public enum Format {
        MULTIPLE_CHOICE,
        SHORT_ANSWER,
        ESSAY,
        CALCULATION,
        PROOF,
        UNSURE
    }

    /** note: 사용자가 직접 봐야 하는 이유(규칙 분석, 없으면 null) */
    public record Item(Long scopeItemId, String newName, Importance importance, Format examFormat, List<String> evidence,
            String note) {
    }

    public record Caution(String text, List<String> evidence) {
    }

    public MemoAnalysis {
        items = items == null ? List.of() : List.copyOf(items);
        cautions = cautions == null ? List.of() : List.copyOf(cautions);
        questions = questions == null ? List.of() : List.copyOf(questions);
    }
}
