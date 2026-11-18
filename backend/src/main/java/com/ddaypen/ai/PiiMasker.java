package com.ddaypen.ai;

import java.util.regex.Pattern;

/**
 * 서비스 기본 AI(무료 티어)로 보내기 전에 개인정보 형태의 문자열을 가린다.
 * 주민등록번호 → 이메일 → 전화번호 순서(주민번호 숫자가 전화번호로 먼저 잡히지 않게).
 */
public final class PiiMasker {

    static final String RRN_MASK = "[주민등록번호]";
    static final String PHONE_MASK = "[전화번호]";
    static final String EMAIL_MASK = "[이메일]";

    // 900101-1234567, 9001011234567 (생년월일 6자리 + 뒷자리 첫 숫자 1~8)
    private static final Pattern RRN = Pattern.compile(
            "(?<!\\d)\\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01])\\s?-?\\s?[1-8]\\d{6}(?!\\d)");
    // 010-1234-5678, 010 1234 5678, 01012345678, +82 10-1234-5678, 02-123-4567, 031-123-4567.
    // 앞자리는 0 또는 +82로 시작해야 한다(20261118 같은 날짜를 전화번호로 보지 않게)
    private static final Pattern PHONE = Pattern.compile(
            "(?<!\\d)(?:\\+82[\\s-]?(?:1[016789]|2|[3-6][1-5]|70)|0(?:1[016789]|2|[3-6][1-5]|70))"
                    + "[\\s.-]?\\d{3,4}[\\s.-]?\\d{4}(?!\\d)");
    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    private PiiMasker() {
    }

    public static String mask(String text) {
        if (text == null) {
            return null;
        }
        String out = RRN.matcher(text).replaceAll(RRN_MASK);
        out = EMAIL.matcher(out).replaceAll(EMAIL_MASK);
        return PHONE.matcher(out).replaceAll(PHONE_MASK);
    }
}
