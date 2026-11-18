package com.ddaypen.note;

import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 규칙 기반 메모 분석의 표현 사전. 값은 application.yml의 ddaypen.memo-rules.*에 있고, 코드 수정 없이 고친다.
 *
 * @param emphasis 강조 표현(같은 문장에 있으면 중요도 높음)
 * @param exclusion 제외 표현(시험에서 빠진다는 말: 확실하지 않음으로 두고 사용자가 정한다)
 * @param uncertain 추측 표현(확실하지 않음)
 * @param formats 출제 형태별 표현(같은 문장에 있으면 그 출제 형태)
 */
@ConfigurationProperties("ddaypen.memo-rules")
public record MemoRules(List<String> emphasis, List<String> exclusion, List<String> uncertain,
        Map<MemoAnalysis.Format, List<String>> formats) {

    public MemoRules {
        emphasis = emphasis == null ? List.of() : List.copyOf(emphasis);
        exclusion = exclusion == null ? List.of() : List.copyOf(exclusion);
        uncertain = uncertain == null ? List.of() : List.copyOf(uncertain);
        formats = formats == null ? Map.of() : Map.copyOf(formats);
    }

    RuleMemoAnalyzer.Dictionary dictionary() {
        return new RuleMemoAnalyzer.Dictionary(emphasis, exclusion, uncertain, formats);
    }
}
