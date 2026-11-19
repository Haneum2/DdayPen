package com.ddaypen.note;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * 프롬프트 문구는 코드에 두지 않고 resources/prompts/*.txt 파일에 둔다(고칠 때 코드를 건드리지 않게).
 * {{이름}} 자리를 값으로 바꾼다. 파일은 시작할 때 한 번 읽는다(없으면 앱이 뜨지 않아 바로 알 수 있다).
 */
@Component
public class PromptTemplates {

    static final String MEMO_SYSTEM = "prompts/memo-analysis.system.txt";
    static final String MEMO_USER = "prompts/memo-analysis.user.txt";
    static final String PHRASING_SYSTEM = "prompts/task-phrasing.system.txt";
    static final String PHRASING_USER = "prompts/task-phrasing.user.txt";

    private final String memoSystem;
    private final String memoUser;
    private final String phrasingSystem;
    private final String phrasingUser;

    public PromptTemplates() {
        this.memoSystem = read(MEMO_SYSTEM);
        this.memoUser = read(MEMO_USER);
        this.phrasingSystem = read(PHRASING_SYSTEM);
        this.phrasingUser = read(PHRASING_USER);
    }

    /** 일정 문구(단계 B) */
    public String phrasingSystem() {
        return phrasingSystem;
    }

    public String phrasingUser(Map<String, String> values) {
        return fill(phrasingUser, values);
    }

    public String memoSystem() {
        return memoSystem;
    }

    public String memoUser(Map<String, String> values) {
        return fill(memoUser, values);
    }

    static String fill(String template, Map<String, String> values) {
        String out = template;
        for (Map.Entry<String, String> e : values.entrySet()) {
            out = out.replace("{{" + e.getKey() + "}}", e.getValue());
        }
        return out;
    }

    private static String read(String path) {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
        } catch (IOException e) {
            throw new UncheckedIOException("프롬프트 파일을 읽지 못했습니다: " + path, e);
        }
    }
}
