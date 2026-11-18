package com.ddaypen.exchange;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * AI 답에서 JSON 객체 하나를 뽑는다. 코드 블록(```json ... ```)을 먼저 보고, 없으면 앞뒤 설명을 건너뛰어
 * 괄호 짝이 맞는 첫 {...}를 쓴다. 순수 계산. 붙여 넣은 값은 믿지 않으므로 뽑은 뒤 반드시 검증한다.
 */
public final class PastedJson {

    private static final Pattern FENCE = Pattern.compile("```[a-zA-Z]*\\s*(.*?)```", Pattern.DOTALL);
    /** ponytail: 앞쪽 '{' 몇 개만 시도(최악 O(n²) 방지). 설명에 중괄호가 아주 많으면 코드 블록으로 감싸 달라고 안내 */
    private static final int MAX_TRIES = 20;

    private PastedJson() {
    }

    public static Optional<JsonNode> extract(ObjectMapper json, String text) {
        if (text == null) {
            return Optional.empty();
        }
        Matcher fence = FENCE.matcher(text);
        while (fence.find()) {
            Optional<JsonNode> node = firstObject(json, fence.group(1));
            if (node.isPresent()) {
                return node;
            }
        }
        return firstObject(json, text);
    }

    private static Optional<JsonNode> firstObject(ObjectMapper json, String text) {
        int start = text.indexOf('{');
        for (int tries = 0; start >= 0 && tries < MAX_TRIES; tries++) {
            int end = matchingBrace(text, start);
            if (end > 0) {
                try {
                    JsonNode node = json.readTree(text.substring(start, end + 1));
                    if (node.isObject()) {
                        return Optional.of(node);
                    }
                } catch (RuntimeException ignored) {
                    // 다음 '{'부터 다시
                }
            }
            start = text.indexOf('{', start + 1);
        }
        return Optional.empty();
    }

    /** start의 '{'와 짝이 맞는 '}' 위치(문자열 안 괄호는 셈하지 않음). 없으면 -1 */
    static int matchingBrace(String text, int start) {
        int depth = 0;
        boolean inString = false;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    inString = false;
                }
            } else if (c == '"') {
                inString = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return i;
            }
        }
        return -1;
    }
}
