package com.ddaypen.ai;

import com.ddaypen.ai.AiUsageLog.KeySource;
import com.ddaypen.common.ApiException;
import com.ddaypen.subject.SubjectService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * 모든 AI 호출의 단일 진입점. 키 할당(본인 키 → 서비스 키), 하루 한도, 월 예산, 호출 기록을 맡는다.
 * 규칙 기반 일정 로직은 이 클래스를 쓰지 않으므로 AI가 막혀도 계속 동작한다.
 */
@Service
public class AiGateway {

    /** 한도 소진 때 프론트가 보여 줄 선택지(PRD 섹션 6) */
    public static final List<String> LIMIT_OPTIONS = List.of("RETRY_TOMORROW", "CONTINUE_WITHOUT_AI", "CONNECT_OWN_KEY");

    private static final Logger log = LoggerFactory.getLogger(AiGateway.class);
    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

    private final AiProvider provider;
    private final AiProperties props;
    private final AiKeyCipher cipher;
    private final UserAiKeyRepository keys;
    private final AiUsageLogRepository logs;
    private final Clock clock;

    public AiGateway(AiProvider provider, AiProperties props, AiKeyCipher cipher, UserAiKeyRepository keys,
            AiUsageLogRepository logs, Clock clock) {
        this.provider = provider;
        this.props = props;
        this.cipher = cipher;
        this.keys = keys;
        this.logs = logs;
        this.clock = clock;
    }

    public AiProvider.Result call(Long userId, AiFeature feature, AiProvider.Request request) {
        Optional<UserAiKey> own = keys.findByUserId(userId);
        KeySource source;
        String apiKey;
        if (own.isPresent()) { // 본인 키: 서비스 한도·예산을 적용하지 않는다
            source = KeySource.USER;
            apiKey = cipher.decrypt(own.get().getEncryptedKey());
        } else {
            source = KeySource.SERVICE;
            apiKey = props.serviceApiKey();
            checkServiceAllowed(userId, feature);
        }

        long started = System.nanoTime();
        try {
            AiProvider.Result result = provider.complete(apiKey, request);
            record(userId, feature, source, result.inputTokens(), result.outputTokens(), started, true, null);
            return result;
        } catch (AiProvider.ProviderException e) {
            record(userId, feature, source, null, null, started, false, e.code());
            if (source == KeySource.USER && "AUTH".equals(e.code())) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_KEY_REJECTED",
                        "등록한 API 키가 거절됐어요. 설정에서 키를 다시 등록해 주세요.");
            }
            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_FAILED", "AI 응답을 받지 못했어요. 잠시 후 다시 시도해 주세요.");
        }
    }

    private void checkServiceAllowed(Long userId, AiFeature feature) {
        if (props.serviceApiKey().isBlank()) {
            throw limited(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE", "지금은 무료 AI를 쓸 수 없어요.");
        }
        // ponytail: 확인과 기록 사이에 동시 호출이 몇 건 더 통과할 수 있다. 사용자가 많아지면 사용자별 잠금이나 원자적 카운터로 바꾼다
        if (budgetExhausted()) {
            throw limited(HttpStatus.TOO_MANY_REQUESTS, "AI_BUDGET_EXHAUSTED",
                    "이번 달 무료 AI 사용량이 모두 소진됐어요. AI 없이 직접 입력하거나 본인 AI를 연동해 주세요.");
        }
        if (usedToday(userId, feature) >= props.limitOf(feature)) {
            throw limited(HttpStatus.TOO_MANY_REQUESTS, "AI_DAILY_LIMIT", "오늘 쓸 수 있는 무료 AI 횟수를 다 썼어요.");
        }
    }

    private static ApiException limited(HttpStatus status, String code, String message) {
        return new ApiException(status, code, message, Map.of("options", LIMIT_OPTIONS));
    }

    long usedToday(Long userId, AiFeature feature) {
        LocalDate today = LocalDate.now(clock.withZone(SubjectService.ZONE));
        Instant from = today.atStartOfDay(SubjectService.ZONE).toInstant();
        return logs.countServiceCalls(userId, feature, from, from.plusSeconds(86_400));
    }

    boolean budgetExhausted() {
        LocalDate first = LocalDate.now(clock.withZone(SubjectService.ZONE)).withDayOfMonth(1);
        Instant from = first.atStartOfDay(SubjectService.ZONE).toInstant();
        Instant to = first.plusMonths(1).atStartOfDay(SubjectService.ZONE).toInstant();
        return logs.sumServiceCost(from, to).compareTo(props.monthlyBudgetKrw()) >= 0;
    }

    /** 기록에는 기능·출처·토큰 수·소요 시간만 남긴다(입력·출력 원문과 키는 남기지 않는다) */
    private void record(Long userId, AiFeature feature, KeySource source, Long in, Long out, long startedNanos,
            boolean success, String errorCode) {
        long ms = (System.nanoTime() - startedNanos) / 1_000_000;
        BigDecimal cost = cost(in, out);
        logs.save(new AiUsageLog(userId, feature, source, provider.type(), provider.model(), in, out, ms, success,
                errorCode, cost, Instant.now(clock)));
        log.info("ai call feature={} source={} model={} inputTokens={} outputTokens={} ms={} success={} error={}",
                feature, source, provider.model(), in, out, ms, success, errorCode);
    }

    /** 추정 비용(원) = (입력 토큰 × 입력 단가 + 출력 토큰 × 출력 단가) ÷ 100만 × 환율 */
    BigDecimal cost(Long in, Long out) {
        BigDecimal usd = BigDecimal.valueOf(in == null ? 0 : in).multiply(props.inputUsdPerMtok())
                .add(BigDecimal.valueOf(out == null ? 0 : out).multiply(props.outputUsdPerMtok()))
                .divide(MILLION, 10, RoundingMode.HALF_UP);
        return usd.multiply(props.usdKrw()).setScale(4, RoundingMode.HALF_UP);
    }
}
