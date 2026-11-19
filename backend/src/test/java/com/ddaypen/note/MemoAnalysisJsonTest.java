package com.ddaypen.note;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.ObjectMapper;

/** needsEvidenceCheck가 생기기 전(3-2)에 저장된 분석 결과도 읽혀야 한다 */
@SpringBootTest
@ActiveProfiles("test")
class MemoAnalysisJsonTest {

    @Autowired
    ObjectMapper json;

    @Test
    void 예전에_저장한_분석_결과도_읽는다() {
        String old = """
                {"items":[{"scopeItemId":10,"newName":null,"importance":"HIGH","examFormat":"ESSAY","evidence":["3장 서술형"],"note":null}],
                 "cautions":[{"text":"계산기 불가","evidence":["계산기는 못 씀"]}],"questions":[]}""";
        MemoAnalysis a = json.readValue(old, MemoAnalysis.class);
        assertThat(a.items().get(0).needsEvidenceCheck()).isFalse();
        assertThat(a.cautions().get(0).needsEvidenceCheck()).isFalse();
    }
}
