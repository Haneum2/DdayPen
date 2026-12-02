package com.ddaypen.ai;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Gemini 오류 분류와 로그용 이유 문구(실제 API는 부르지 않음) */
class GeminiProviderTest {

    @Test
    void 틀린_키의_400은_AUTH이고_그_밖의_400은_OTHER다() {
        assertThat(GeminiProvider.classify(400, "API key not valid. Please pass a valid API key.").code()).isEqualTo("AUTH");
        assertThat(GeminiProvider.classify(401, "").code()).isEqualTo("AUTH");
        assertThat(GeminiProvider.classify(400, "User location is not supported for the API use.").code()).isEqualTo("OTHER");
        assertThat(GeminiProvider.classify(403, "").code()).isEqualTo("FORBIDDEN");
        assertThat(GeminiProvider.classify(404, null).code()).isEqualTo("OTHER");
        assertThat(GeminiProvider.classify(429, "").code()).isEqualTo("RATE_LIMIT");
        assertThat(GeminiProvider.classify(503, "").code()).isEqualTo("SERVER");
    }

    @Test
    void 로그용_이유는_키_형태를_가리고_짧게_자른다() {
        assertThat(GeminiProvider.safeReason("bad key AIzaSyA1b2-C3_d4\n  more"))
                .isEqualTo("bad key AIza*** more").doesNotContain("SyA1b2");
        assertThat(GeminiProvider.safeReason("x".repeat(500))).hasSize(201);
        assertThat(GeminiProvider.safeReason(null)).isEmpty();
    }
}
