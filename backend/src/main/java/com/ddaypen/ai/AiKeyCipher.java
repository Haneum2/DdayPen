package com.ddaypen.ai;

import com.ddaypen.common.ApiException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * 사용자 AI 키 암호화: AES-256-GCM(JDK 기본). 레코드마다 무작위 12바이트 IV, 저장 형식은 base64(IV ‖ 암호문+태그).
 * 마스터 키는 환경 변수 DDAYPEN_AI_KEY_SECRET(base64 32바이트)로만 받는다. 위·변조나 다른 키로 풀면 실패한다.
 */
@Component
public class AiKeyCipher {

    /** 키를 바꾸면 올리고, 옛 버전 레코드는 다시 암호화한다(지금은 1뿐) */
    public static final int VERSION = 1;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKey key; // 설정이 없으면 null: 본인 키 등록만 막고 앱은 뜬다
    private final SecureRandom random = new SecureRandom();

    public AiKeyCipher(AiProperties props) {
        this.key = parse(props.keySecret());
    }

    static SecretKey parse(String base64) {
        if (base64 == null || base64.isBlank()) {
            return null;
        }
        byte[] raw = Base64.getDecoder().decode(base64.trim());
        if (raw.length != 32) {
            throw new IllegalStateException("DDAYPEN_AI_KEY_SECRET은 base64로 인코딩한 32바이트여야 합니다.");
        }
        return new SecretKeySpec(raw, "AES");
    }

    public String encrypt(String plain) {
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, requireKey(), new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + encrypted.length)
                    .put(iv).put(encrypted).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AI 키를 암호화하지 못했습니다.");
        }
    }

    public String decrypt(String stored) {
        try {
            byte[] all = Base64.getDecoder().decode(stored);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, requireKey(), new GCMParameterSpec(TAG_BITS, all, 0, IV_BYTES));
            return new String(cipher.doFinal(all, IV_BYTES, all.length - IV_BYTES), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("AI 키를 복호화하지 못했습니다."); // 원인 메시지에 키를 싣지 않는다
        }
    }

    private SecretKey requireKey() {
        if (key == null) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_KEY_STORAGE_OFF",
                    "지금은 본인 AI 키를 등록할 수 없어요. 잠시 후 다시 시도해 주세요.");
        }
        return key;
    }
}
