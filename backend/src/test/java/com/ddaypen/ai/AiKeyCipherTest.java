package com.ddaypen.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ddaypen.common.ApiException;
import java.math.BigDecimal;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** AES-256-GCM 키 암호화 */
class AiKeyCipherTest {

    static final String SECRET_A = Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());
    static final String SECRET_B = Base64.getEncoder().encodeToString("fedcba9876543210fedcba9876543210".getBytes());
    static final String KEY = "sk-ant-api03-test-key-0000000000-abcd";

    static AiKeyCipher cipher(String secret) {
        return new AiKeyCipher(new AiProperties("", secret, "m", Map.of(), BigDecimal.ONE, BigDecimal.ONE,
                BigDecimal.ONE, BigDecimal.ONE));
    }

    @Test
    void 암호화한_값은_원문을_담지_않고_되돌리면_원문() {
        AiKeyCipher c = cipher(SECRET_A);
        String stored = c.encrypt(KEY);
        assertThat(stored).doesNotContain(KEY).doesNotContain("abcd");
        assertThat(c.decrypt(stored)).isEqualTo(KEY);
    }

    @Test
    void 같은_키도_매번_다른_값으로_저장된다() {
        AiKeyCipher c = cipher(SECRET_A);
        assertThat(c.encrypt(KEY)).isNotEqualTo(c.encrypt(KEY)); // 레코드마다 무작위 IV
    }

    @Test
    void 다른_마스터_키나_바뀐_값으로는_풀_수_없고_오류에_키가_남지_않는다() {
        String stored = cipher(SECRET_A).encrypt(KEY);
        assertThatThrownBy(() -> cipher(SECRET_B).decrypt(stored))
                .isInstanceOf(IllegalStateException.class).message().doesNotContain(KEY);

        byte[] raw = Base64.getDecoder().decode(stored);
        raw[raw.length - 1] ^= 1; // 한 비트 변조
        String tampered = Base64.getEncoder().encodeToString(raw);
        assertThatThrownBy(() -> cipher(SECRET_A).decrypt(tampered)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 마스터_키_설정이_없으면_등록만_막는다() {
        AiKeyCipher c = cipher("");
        assertThatThrownBy(() -> c.encrypt(KEY)).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("AI_KEY_STORAGE_OFF");
    }

    @Test
    void 마스터_키가_32바이트가_아니면_시작할_때_알린다() {
        String short16 = Base64.getEncoder().encodeToString("0123456789abcdef".getBytes());
        assertThatThrownBy(() -> cipher(short16)).isInstanceOf(IllegalStateException.class);
    }
}
