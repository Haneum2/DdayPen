package com.ddaypen.note;

import static org.assertj.core.api.Assertions.assertThat;

import com.ddaypen.note.RuleMemoAnalyzer.Dictionary;
import com.ddaypen.note.RuleMemoAnalyzer.Finding;
import com.ddaypen.note.RuleMemoAnalyzer.Item;
import com.ddaypen.note.RuleMemoAnalyzer.Result;
import com.ddaypen.subject.Importance;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 규칙 기반 메모 분석(AI 없음). 사전은 application.properties와 같은 값 */
class RuleMemoAnalyzerTest {

    static final Dictionary DICT = new Dictionary(
            List.of("꼭", "반드시", "중요", "시험에 나", "출제", "나온다", "강조", "핵심"),
            List.of("제외", "안 나온", "빼고", "범위 아님", "안 봐도", "중요하지 않"),
            List.of("아마", "것 같", "수도 있"));

    static final List<Item> ITEMS = List.of(
            new Item(11L, "3장"), new Item(12L, "4장"), new Item(13L, "5장"), new Item(14L, "B-tree"));

    static Finding find(Result r, long id) {
        return r.findings().stream().filter(f -> f.scopeItemId() == id).findFirst().orElse(null);
    }

    @Test
    void 강조_표현이_같은_문장에_있으면_높음_없으면_보통() {
        Result r = RuleMemoAnalyzer.analyze("3장은 꼭 나온다고 하셨다. 4장도 범위에 들어감.", ITEMS, DICT);

        assertThat(find(r, 11).importance()).isEqualTo(Importance.HIGH);
        assertThat(find(r, 11).evidence()).containsExactly("3장은 꼭 나온다고 하셨다.");
        assertThat(find(r, 12).importance()).isEqualTo(Importance.NORMAL);
        assertThat(find(r, 12).note()).isNull();
    }

    @Test
    void 메모에_이름이_없는_항목은_만들지도_건드리지도_않는다() {
        Result r = RuleMemoAnalyzer.analyze("6장 해시 테이블이 시험에 나온다! 서술형으로 낸다고 함.", ITEMS, DICT);

        assertThat(r.findings()).isEmpty(); // "6장"은 범위 항목에 없으니 만들지 않는다
        assertThat(r.unlinked()).containsExactly("6장 해시 테이블이 시험에 나온다!"); // 보여 주기만
        // 출제 형태("서술형")도 결과 구조에 없다
    }

    @Test
    void 제외_표현은_확실하지_않음으로_두고_사용자가_정하게_한다() {
        Result r = RuleMemoAnalyzer.analyze("5장은 이번 시험 범위 아님. 꼭 5장만 빼고 보라고 하심", ITEMS, DICT);
        Finding f = find(r, 13);
        assertThat(f.importance()).isEqualTo(Importance.UNSURE);
        assertThat(f.note()).contains("빠질 수 있다");
        assertThat(f.evidence()).hasSize(2);
    }

    @Test
    void 추측_표현은_확실하지_않음() {
        Result r = RuleMemoAnalyzer.analyze("4장은 아마 나올 것 같음", ITEMS, DICT);
        assertThat(find(r, 12).importance()).isEqualTo(Importance.UNSURE);
    }

    @Test
    void 숫자_경계와_띄어쓰기_대소문자() {
        Result r = RuleMemoAnalyzer.analyze("13장은 중요. 3 장 복습. b-tree 핵심", ITEMS, DICT);

        assertThat(find(r, 11).evidence()).containsExactly("3 장 복습."); // "13장"에 붙지 않는다
        assertThat(find(r, 11).importance()).isEqualTo(Importance.NORMAL);
        assertThat(find(r, 14).importance()).isEqualTo(Importance.HIGH);
    }

    @Test
    void 줄바꿈으로도_문장을_나누고_결과는_범위_순서() {
        Result r = RuleMemoAnalyzer.analyze("4장 출제\n3장 언급", ITEMS, DICT);
        assertThat(r.findings()).extracting(Finding::scopeItemId).containsExactly(11L, 12L);
    }

    @Test
    void 사전을_바꾸면_결과가_바뀐다() {
        Dictionary custom = new Dictionary(List.of("별표"), List.of(), List.of());
        Result r = RuleMemoAnalyzer.analyze("3장 별표 세 개", ITEMS, custom);
        assertThat(find(r, 11).importance()).isEqualTo(Importance.HIGH);
        assertThat(RuleMemoAnalyzer.analyze("3장 꼭", ITEMS, custom).findings().get(0).importance()).isEqualTo(Importance.NORMAL);
    }

    @Test
    void 같은_문장의_출제_형태_표현을_찾고_섞이면_확실하지_않음() {
        Dictionary dict = new Dictionary(DICT.emphasis(), DICT.exclusion(), DICT.uncertain(),
                java.util.Map.of(MemoAnalysis.Format.ESSAY, List.of("서술형"), MemoAnalysis.Format.MULTIPLE_CHOICE, List.of("객관식")));
        Result r = RuleMemoAnalyzer.analyze("3장 서술형으로 나옴. 4장은 객관식. 4장 서술형도 있음", ITEMS, dict);
        assertThat(find(r, 11).examFormat()).isEqualTo(MemoAnalysis.Format.ESSAY);
        assertThat(find(r, 12).examFormat()).isEqualTo(MemoAnalysis.Format.UNSURE);
        assertThat(RuleMemoAnalyzer.analyze("3장 중요", ITEMS, dict).findings().get(0).examFormat()).isNull();
    }
}
