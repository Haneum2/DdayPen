package com.ddaypen.ai;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 서비스 기본 AI로 보내기 전 개인정보 형태 가리기 */
class PiiMaskerTest {

    @Test
    void 휴대전화_여러_형태를_가린다() {
        assertThat(PiiMasker.mask("010-1234-5678")).isEqualTo("[전화번호]");
        assertThat(PiiMasker.mask("연락은 01012345678로")).isEqualTo("연락은 [전화번호]로");
        assertThat(PiiMasker.mask("010 1234 5678")).isEqualTo("[전화번호]");
        assertThat(PiiMasker.mask("010.1234.5678")).isEqualTo("[전화번호]");
        assertThat(PiiMasker.mask("+82 10-1234-5678")).isEqualTo("[전화번호]");
    }

    @Test
    void 지역번호_전화도_가린다() {
        assertThat(PiiMasker.mask("학과 사무실 02-123-4567")).isEqualTo("학과 사무실 [전화번호]");
        assertThat(PiiMasker.mask("031-1234-5678")).isEqualTo("[전화번호]");
    }

    @Test
    void 이메일과_주민등록번호를_가린다() {
        assertThat(PiiMasker.mask("과제는 ta.kim+ds@univ.ac.kr 로")).isEqualTo("과제는 [이메일] 로");
        assertThat(PiiMasker.mask("900101-1234567")).isEqualTo("[주민등록번호]");
        assertThat(PiiMasker.mask("9001012234567")).isEqualTo("[주민등록번호]");
    }

    @Test
    void 시험_메모에_흔한_숫자는_건드리지_않는다() {
        String memo = "2026-11-27 시험, 3장 p.120-145, 20261118 공지, 점수 30%, 학번 20231234, 문제 1~10번";
        assertThat(PiiMasker.mask(memo)).isEqualTo(memo);
    }

    @Test
    void 빈_값과_null() {
        assertThat(PiiMasker.mask("")).isEmpty();
        assertThat(PiiMasker.mask(null)).isNull();
    }
}
