package com.ddaypen.exchange;

import com.ddaypen.common.ApiException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StreamUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * "내 AI에 물어보기": 프롬프트를 내보내고(요청 ID 발급), 사용자가 AI 채팅 앱에서 받은 답을 가져온다.
 * 서비스 AI를 부르지 않으므로 AI 한도·월 예산·호출 기록과 무관하다. 남용 방지로 사용자당 분당 요청 수만 제한한다.
 * 프롬프트와 붙여 넣은 원문은 저장·로그하지 않는다.
 */
@Service
public class ManualExchange {

    /** ddaypen.exchange.*: 요청 ID 유효 시간(분), 사용자당 분당 요청 수(내보내기·가져오기 합), 붙여 넣기 최대 글자 수 */
    @ConfigurationProperties("ddaypen.exchange")
    public record Properties(@DefaultValue("60") long ttlMinutes, @DefaultValue("10") int perMinute,
            @DefaultValue("20000") int maxPasteChars) {
    }

    public record Issued(String requestId, String prompt, Instant expiresAt) {

        @Override
        public String toString() {
            return "Issued[" + requestId + ", prompt=***]";
        }
    }

    static final String MANUAL_TEMPLATE = "prompts/exchange-manual.txt";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ExchangeRequestRepository requests;
    private final Properties props;
    private final ObjectMapper json;
    private final Clock clock;
    private final String manualTemplate;
    /** ponytail: 서버 한 대 기준 메모리 값(AiGateway의 잠시 닫힘과 같음), 여러 대면 공유 저장소로 */
    private final Map<Long, Deque<Instant>> recent = new ConcurrentHashMap<>();

    public ManualExchange(ExchangeRequestRepository requests, Properties props, ObjectMapper json, Clock clock) {
        this.requests = requests;
        this.props = props;
        this.json = json;
        this.clock = clock;
        try {
            this.manualTemplate = StreamUtils.copyToString(new ClassPathResource(MANUAL_TEMPLATE).getInputStream(),
                    StandardCharsets.UTF_8).strip();
        } catch (IOException e) {
            throw new UncheckedIOException("프롬프트 파일을 읽지 못했습니다: " + MANUAL_TEMPLATE, e);
        }
    }

    /** 요청 ID를 발급하고, 작업 프롬프트 뒤에 수동용 지시(요청 ID 포함)를 덧붙인다 */
    public <C> Issued issue(Long userId, ExchangeTask<C, ?> task, Long targetId, C input) {
        throttle(userId);
        Instant now = Instant.now(clock);
        requests.deleteByExpiresAtBefore(now.minus(Duration.ofDays(1)));
        String id = "DP-" + HexFormat.of().withUpperCase().formatHex(randomBytes());
        Instant expiresAt = now.plus(Duration.ofMinutes(props.ttlMinutes()));
        requests.save(new ExchangeRequest(id, userId, task.kind(), targetId, task.fingerprint(input), now, expiresAt));
        String prompt = task.prompt(input) + "\n\n" + manualTemplate.replace("{{requestId}}", id);
        return new Issued(id, prompt, expiresAt);
    }

    /**
     * 붙여 넣은 답을 검사해 결과를 돌려준다. 순서: 분당 제한 → 길이 → JSON 추출 → 요청 ID(소유자·대상·사용 여부·만료·입력 변경)
     * → 작업 스키마. 하나라도 틀리면 어디가 왜 틀렸는지 담아 던진다(호출한 쪽 트랜잭션은 바뀌는 것이 없다).
     */
    public <C, R> R accept(Long userId, ExchangeTask<C, R> task, Long targetId, C input, String pasted) {
        throttle(userId);
        if (pasted == null || pasted.isBlank()) {
            throw invalid(HttpStatus.BAD_REQUEST, "PASTE_EMPTY", "AI 답을 붙여 넣어 주세요.", List.of());
        }
        if (pasted.length() > props.maxPasteChars()) {
            throw invalid(HttpStatus.BAD_REQUEST, "PASTE_TOO_LONG",
                    "붙여 넣은 글이 너무 길어요(" + props.maxPasteChars() + "자까지). JSON 코드 블록만 복사해 주세요.", List.of());
        }
        JsonNode root = PastedJson.extract(json, pasted).orElseThrow(() -> pasted.indexOf('{') < 0
                ? invalid(HttpStatus.UNPROCESSABLE_CONTENT, "PASTE_NO_JSON", "붙여 넣은 글에서 JSON을 찾지 못했어요.", List.of())
                : invalid(HttpStatus.UNPROCESSABLE_CONTENT, "PASTE_BAD_JSON", "JSON이 중간에 끊겼거나 형식이 깨졌어요.", List.of()));

        JsonNode rid = root.get("requestId");
        if (rid == null || !rid.isString() || rid.asString().isBlank()) {
            throw invalid(HttpStatus.UNPROCESSABLE_CONTENT, "PASTE_INVALID", "결과에 요청 ID가 없어요.",
                    List.of(new Problem("requestId", "프롬프트에 있던 요청 ID(DP-로 시작)가 결과 JSON에 그대로 있어야 해요.")));
        }
        // 남의 요청 ID도 "없음"과 똑같이 답한다(있는지 드러내지 않음)
        ExchangeRequest request = requests.findByIdAndUserId(rid.asString().trim(), userId)
                .orElseThrow(() -> invalid(HttpStatus.UNPROCESSABLE_CONTENT, "EXCHANGE_NOT_FOUND",
                        "요청 ID가 맞지 않아요. 이 화면에서 복사한 프롬프트의 답인지 확인해 주세요.", List.of()));
        if (!request.getKind().equals(task.kind()) || !request.getTargetId().equals(targetId)) {
            throw invalid(HttpStatus.UNPROCESSABLE_CONTENT, "EXCHANGE_OTHER_TARGET", "다른 메모의 프롬프트로 받은 답이에요.", List.of());
        }
        if (request.getUsedAt() != null) {
            throw invalid(HttpStatus.CONFLICT, "EXCHANGE_USED", "이미 가져온 답이에요. 다시 하려면 프롬프트를 새로 복사해 주세요.", List.of());
        }
        if (Instant.now(clock).isAfter(request.getExpiresAt())) {
            throw invalid(HttpStatus.GONE, "EXCHANGE_EXPIRED", "프롬프트의 유효 시간(" + props.ttlMinutes()
                    + "분)이 지났어요. 프롬프트를 새로 복사해 주세요.", List.of());
        }
        if (!request.getFingerprint().equals(task.fingerprint(input))) {
            throw invalid(HttpStatus.CONFLICT, "EXCHANGE_STALE",
                    "프롬프트를 복사한 뒤 메모나 범위 항목이 바뀌었어요. 프롬프트를 새로 복사해 주세요.", List.of());
        }

        ExchangeTask.Checked<R> checked = task.check(root, input);
        if (!checked.problems().isEmpty()) {
            throw invalid(HttpStatus.UNPROCESSABLE_CONTENT, "PASTE_INVALID", "결과에서 고칠 곳이 있어요.", checked.problems());
        }
        request.markUsed(Instant.now(clock));
        return checked.value();
    }

    /** 사용자당 1분에 perMinute번까지 */
    private void throttle(Long userId) {
        Instant now = Instant.now(clock);
        Deque<Instant> times = recent.computeIfAbsent(userId, k -> new ArrayDeque<>());
        synchronized (times) {
            while (!times.isEmpty() && !times.peekFirst().isAfter(now.minusSeconds(60))) {
                times.pollFirst();
            }
            if (times.size() >= props.perMinute()) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "EXCHANGE_RATE_LIMIT", "요청이 너무 잦아요. 1분 뒤에 다시 해 주세요.");
            }
            times.addLast(now);
        }
    }

    /** 테스트용 */
    void resetThrottle() {
        recent.clear();
    }

    private static ApiException invalid(HttpStatus status, String code, String message, List<Problem> problems) {
        return new ApiException(status, code, message, Map.of("problems", problems));
    }

    private static byte[] randomBytes() {
        byte[] b = new byte[6];
        RANDOM.nextBytes(b);
        return b;
    }
}
