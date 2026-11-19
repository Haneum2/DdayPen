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
 * 모든 AI 호출의 단일 진입점. 우선순위: (1) 사용자 본인 키 → (2) 켜져 있고 한도가 남은 서비스 기본 AI →
 * (3) 둘 다 안 되면 선택지 응답(내일 다시 / 내 AI에 물어보기 / AI 없이 규칙으로)을 던져 화면이 규칙 기반으로 이어 가게 한다.
 * 규칙 기반 일정 로직은 이 클래스를 쓰지 않으므로 AI가 막혀도 계속 동작한다.
 */
@Service
public class AiGateway {

    /** 한도 소진 때 프론트가 보여 줄 선택지(PRD 섹션 6) */
    public static final List<String> LIMIT_OPTIONS = List.of("RETRY_TOMORROW", "ASK_MY_AI", "CONTINUE_WITHOUT_AI");
    /** 서비스 기본 AI가 꺼져 있을 때: 기다려도 소용없으니 "내일 다시"는 뺀다 */
    public static final List<String> OFF_OPTIONS = List.of("ASK_MY_AI", "CONTINUE_WITHOUT_AI");
    /** 공급자 오류 등: 규칙으로 이어 가기만 */
    public static final List<String> FAIL_OPTIONS = List.of("CONTINUE_WITHOUT_AI");

    private static final Logger log = LoggerFactory.getLogger(AiGateway.class);
    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

    private final AiProviders providers;
    private final AiProperties props;
    private final AiKeyCipher cipher;
    private final UserAiKeyRepository keys;
    private final AiUsageLogRepository logs;
    private final Clock clock;

    /** 서비스 기본 AI가 429를 준 뒤 다시 부르지 않을 시각까지. ponytail: 서버 한 대 기준 메모리 값, 여러 대면 공유 저장소로 */
    private volatile Instant serviceClosedUntil = Instant.MIN;

    public AiGateway(AiProviders providers, AiProperties props, AiKeyCipher cipher, UserAiKeyRepository keys,
            AiUsageLogRepository logs, Clock clock) {
        this.providers = providers;
        this.props = props;
        this.cipher = cipher;
        this.keys = keys;
        this.logs = logs;
        this.clock = clock;
    }

    public AiProvider.Result call(Long userId, AiFeature feature, AiProvider.Request request) {
        Optional<UserAiKey> own = keys.findByUserId(userId);
        KeySource source;
        AiProvider provider;
        String apiKey;
        AiProvider.Request toSend;
        if (own.isPresent()) { // (1) 본인 키: 서비스 한도·예산·잠시 닫힘과 무관
            source = KeySource.USER;
            provider = providers.get(own.get().getProvider());
            try {
                apiKey = cipher.decrypt(own.get().getEncryptedKey());
            } catch (IllegalStateException e) { // 마스터 키(DDAYPEN_AI_KEY_SECRET)가 바뀌었거나 비어 있음. 키·원문은 싣지 않는다
                throw new ApiException(HttpStatus.CONFLICT, "AI_KEY_UNREADABLE",
                        "등록한 API 키를 읽지 못했어요. 설정에서 키를 지우고 다시 등록해 주세요.",
                        Map.of("options", FAIL_OPTIONS));
            }
            toSend = request;
        } else { // (2) 서비스 기본 AI
            checkServiceAllowed(userId, feature);
            source = KeySource.SERVICE;
            provider = providers.get(props.defaultAi().provider());
            apiKey = props.serviceApiKey();
            toSend = request.withUser(PiiMasker.mask(request.user())); // 무료 티어는 제품 개선에 쓰일 수 있어 가린다
        }

        long started = System.nanoTime();
        try {
            AiProvider.Result result = provider.complete(apiKey, toSend);
            record(userId, feature, source, provider, result, started, null);
            return result;
        } catch (AiProvider.ProviderException e) {
            record(userId, feature, source, provider, null, started, e.code());
            throw translate(source, e);
        }
    }

    private ApiException translate(KeySource source, AiProvider.ProviderException e) {
        if (source == KeySource.SERVICE && "RATE_LIMIT".equals(e.code())) {
            // 공급자의 분당 한도·일일 쿼터 소진: 잠시 닫아 두고 같은 공급자를 계속 두드리지 않는다
            closeService();
            return limited(HttpStatus.TOO_MANY_REQUESTS, "AI_PROVIDER_LIMIT",
                    "무료 AI 사용량이 잠시 가득 찼어요. 나중에 다시 쓰거나 AI 없이 이어서 할 수 있어요.", LIMIT_OPTIONS);
        }
        if (source == KeySource.SERVICE && "CREDIT".equals(e.code())) {
            // 게이트웨이 402(크레딧 소진·부족): 한도 소진과 같은 선택지로
            closeService();
            return limited(HttpStatus.TOO_MANY_REQUESTS, "AI_BUDGET_EXHAUSTED", "이번 달 무료 AI 사용량이 모두 소진됐어요.",
                    LIMIT_OPTIONS);
        }
        if (source == KeySource.SERVICE && "AUTH".equals(e.code())) {
            // 서비스 키 비활성·해지·관리자 비활성: 기다려도 소용없으니 닫고 "내 AI에 물어보기"·규칙 기반으로 보낸다
            closeService();
            log.warn("service AI key rejected provider={}: check the key in the provider console", props.defaultAi().provider());
            return limited(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE", "지금은 무료 AI를 쓸 수 없어요.", OFF_OPTIONS);
        }
        if (source == KeySource.USER && "AUTH".equals(e.code())) {
            return new ApiException(HttpStatus.BAD_GATEWAY, "AI_KEY_REJECTED",
                    "등록한 API 키가 거절됐어요. 설정에서 키를 다시 등록해 주세요.", Map.of("options", FAIL_OPTIONS));
        }
        if (source == KeySource.USER && ("RATE_LIMIT".equals(e.code()) || "CREDIT".equals(e.code()))) {
            return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "AI_OWN_KEY_LIMIT",
                    "본인 API 키의 사용량 한도에 걸렸어요. 공급자 콘솔에서 한도를 확인해 주세요.", Map.of("options", FAIL_OPTIONS));
        }
        return new ApiException(HttpStatus.BAD_GATEWAY, "AI_FAILED", "AI 응답을 받지 못했어요. 잠시 후 다시 시도해 주세요.",
                Map.of("options", FAIL_OPTIONS));
    }

    private void closeService() {
        serviceClosedUntil = Instant.now(clock).plusSeconds(props.defaultAi().cooldownSeconds());
    }

    private void checkServiceAllowed(Long userId, AiFeature feature) {
        AiProperties.DefaultAi config = props.defaultAi();
        if (!props.serviceConfigured()) {
            throw limited(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE", "지금은 무료 AI를 쓸 수 없어요.", OFF_OPTIONS);
        }
        if (Instant.now(clock).isBefore(serviceClosedUntil)) {
            throw limited(HttpStatus.TOO_MANY_REQUESTS, "AI_PROVIDER_LIMIT",
                    "무료 AI 사용량이 잠시 가득 찼어요. 나중에 다시 쓰거나 AI 없이 이어서 할 수 있어요.", LIMIT_OPTIONS);
        }
        // ponytail: 확인과 기록 사이에 동시 호출이 몇 건 더 통과할 수 있다. 사용자가 많아지면 사용자별 잠금이나 원자적 카운터로
        if (budgetExhausted()) {
            throw limited(HttpStatus.TOO_MANY_REQUESTS, "AI_BUDGET_EXHAUSTED", "이번 달 무료 AI 사용량이 모두 소진됐어요.",
                    LIMIT_OPTIONS);
        }
        if (logs.countAllServiceCalls(monthStart(), monthStart(1)) >= config.serviceMonthlyLimit()
                || logs.countAllServiceCalls(dayStart(), dayStart().plusSeconds(86_400)) >= config.serviceDailyLimit()) {
            throw limited(HttpStatus.TOO_MANY_REQUESTS, "AI_SERVICE_LIMIT", "오늘은 무료 AI를 찾는 사람이 많아 다 썼어요.",
                    LIMIT_OPTIONS);
        }
        if (usedToday(userId, feature) >= props.limitOf(feature)) {
            throw limited(HttpStatus.TOO_MANY_REQUESTS, "AI_DAILY_LIMIT", "오늘 쓸 수 있는 무료 AI 횟수를 다 썼어요.",
                    LIMIT_OPTIONS);
        }
    }

    private static ApiException limited(HttpStatus status, String code, String message, List<String> options) {
        return new ApiException(status, code, message, Map.of("options", options));
    }

    /** 테스트용: 잠시 닫힘을 푼다 */
    void reopenService() {
        serviceClosedUntil = Instant.MIN;
    }

    /** 지금 서비스 기본 AI를 부를 수 있는지(설정·잠시 닫힘·예산 기준. 사용자별 한도는 따로) */
    boolean serviceAvailable() {
        return props.serviceConfigured() && !Instant.now(clock).isBefore(serviceClosedUntil) && !budgetExhausted();
    }

    long usedToday(Long userId, AiFeature feature) {
        return logs.countServiceCalls(userId, feature, dayStart(), dayStart().plusSeconds(86_400));
    }

    boolean budgetExhausted() {
        return logs.sumServiceCost(monthStart(), monthStart(1)).compareTo(props.defaultAi().monthlyBudgetKrw()) >= 0;
    }

    private Instant dayStart() {
        return LocalDate.now(clock.withZone(SubjectService.ZONE)).atStartOfDay(SubjectService.ZONE).toInstant();
    }

    private Instant monthStart() {
        return monthStart(0);
    }

    private Instant monthStart(int plusMonths) {
        LocalDate first = LocalDate.now(clock.withZone(SubjectService.ZONE)).withDayOfMonth(1).plusMonths(plusMonths);
        return first.atStartOfDay(SubjectService.ZONE).toInstant();
    }

    /**
     * 기록에는 기능·출처·토큰 수·소요 시간·비용만 남긴다(입력·출력 원문과 키는 남기지 않는다).
     * 비용(원): 공급자가 실제 비용(billing.cost_krw)을 주면 그 값, 아니면 단가로 추정. 본인 키 요금은 본인 계정이라 0
     */
    private void record(Long userId, AiFeature feature, KeySource source, AiProvider provider, AiProvider.Result result,
            long startedNanos, String errorCode) {
        long ms = (System.nanoTime() - startedNanos) / 1_000_000;
        Long in = result == null ? null : result.inputTokens();
        Long out = result == null ? null : result.outputTokens();
        AiProvider.Billing billing = result == null ? null : result.billing();
        BigDecimal cost = BigDecimal.ZERO;
        if (source == KeySource.SERVICE) {
            cost = billing != null && billing.costKrw() != null ? billing.costKrw().setScale(4, RoundingMode.HALF_UP)
                    : cost(in, out);
        }
        BigDecimal usd = billing == null ? null : billing.costUsd();
        BigDecimal credit = billing == null ? null : billing.deductedCredit();
        boolean success = result != null;
        logs.save(new AiUsageLog(userId, feature, source, provider.type(), provider.model(), in, out, ms, success,
                errorCode, cost, usd, credit, Instant.now(clock)));
        log.info("ai call feature={} source={} provider={} model={} inputTokens={} outputTokens={} ms={} success={} error={}"
                + " costKrw={} deductedCredit={}",
                feature, source, provider.type(), provider.model(), in, out, ms, success, errorCode, cost, credit);
    }

    /** 추정 비용(원) = (입력 토큰 × 입력 단가 + 출력 토큰 × 출력 단가) ÷ 100만 × 환율. 무료 티어는 단가 0 */
    BigDecimal cost(Long in, Long out) {
        AiProperties.DefaultAi c = props.defaultAi();
        BigDecimal usd = BigDecimal.valueOf(in == null ? 0 : in).multiply(c.inputUsdPerMtok())
                .add(BigDecimal.valueOf(out == null ? 0 : out).multiply(c.outputUsdPerMtok()))
                .divide(MILLION, 10, RoundingMode.HALF_UP);
        return usd.multiply(c.usdKrw()).setScale(4, RoundingMode.HALF_UP);
    }
}
