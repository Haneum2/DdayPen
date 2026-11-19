package com.ddaypen.schedule;

import com.ddaypen.common.ApiException;
import com.ddaypen.note.MemoAnalysis;
import com.ddaypen.note.NoteService;
import com.ddaypen.schedule.ScheduleEngine.Day;
import com.ddaypen.schedule.ScheduleEngine.Input;
import com.ddaypen.schedule.ScheduleEngine.ItemIn;
import com.ddaypen.schedule.ScheduleEngine.Plan;
import com.ddaypen.schedule.ScheduleEngine.Reason;
import com.ddaypen.schedule.ScheduleEngine.Shortage;
import com.ddaypen.schedule.ScheduleEngine.SubjectIn;
import com.ddaypen.schedule.ScheduleEngine.Task;
import com.ddaypen.schedule.ScheduleEngine.TaskKey;
import com.ddaypen.schedule.ScheduleEngine.Warning;
import com.ddaypen.schedule.Revisions.Baseline;
import com.ddaypen.schedule.Revisions.Change;
import com.ddaypen.schedule.Revisions.RevisionPreview;
import com.ddaypen.schedule.Revisions.SnapTask;
import com.ddaypen.schedule.TaskPhraser.Line;
import com.ddaypen.schedule.TaskPhraser.Outcome;
import com.ddaypen.schedule.TaskPhraser.Phrase;
import com.ddaypen.subject.Exam;
import com.ddaypen.subject.Importance;
import com.ddaypen.subject.SubjectService;
import com.ddaypen.user.ProfileController.StudyMinutes;
import com.ddaypen.user.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** DB에서 입력을 모아 엔진을 돌리고, 사용자가 수락하면 저장한다. */
@Service
public class ScheduleService {

    /**
     * 미리보기 결과. previewHash로 수락할 때 본 것과 같은 일정인지 확인한다(규칙 일정만으로 계산, 문구는 넣지 않음).
     * phrasing: 문구 출처 AI 또는 RULE. phrasingCode: RULE이 된 이유(AI_DAILY_LIMIT 등, 없으면 null).
     * revision: 저장된 일정이 있을 때(재조정) 변경 전·후 비교, 처음 만들 때는 null
     */
    public record Preview(LocalDate start, List<PreviewTask> tasks, List<Day> days, Shortage shortage,
            List<Warning> warnings, String previewHash, String phrasing, String phrasingCode,
            RevisionPreview revision) {
    }

    /** 플래너의 재조정 안내. reasons가 비어 있지 않으면 "반영되지 않은 변경이 있어요"를 보여 준다 */
    public record Status(boolean hasTasks, List<Change> reasons, String summary) {
    }

    /** 미리보기·수락이 같이 쓰는 계산 재료. existing이 있으면 재조정이다 */
    private record Ctx(Input input, Plan plan, List<StudyTask> existing, Optional<ScheduleRevision> last) {

        boolean revising() {
            return !existing.isEmpty();
        }
    }

    /** 엔진 항목 + AI 문구. detail이 null이면 규칙 문구만 있다. reason.text는 AI 이유가 있으면 그것 */
    public record PreviewTask(LocalDate date, long subjectId, Long scopeItemId, TaskKind kind, String title,
            int minutes, Reason reason, String detail) {

        static PreviewTask of(Task t, Phrase p, boolean changed) {
            Reason reason = new Reason(t.reason().code(), p == null ? StudyTask.ruleReason(t, changed) : p.reason());
            return new PreviewTask(t.date(), t.subjectId(), t.scopeItemId(), t.kind(), t.title(), t.minutes(), reason,
                    p == null ? null : p.detail());
        }
    }

    /** 미리보기 때 받은 AI 문구. 수락할 때 AI를 다시 부르지 않고, 브라우저가 보낸 문구도 믿지 않으려고 서버에 둔다 */
    private record Phrased(String previewHash, Outcome outcome, Instant at) {
    }

    static final Duration PHRASE_TTL = Duration.ofMinutes(30);

    private final ScheduleEngine engine;
    private final SubjectService subjects;
    private final UserRepository users;
    private final StudyTaskRepository tasks;
    private final NoteService notes;
    private final TaskPhraser phraser;
    private final Clock clock;
    /** ponytail: 서버 한 대 기준 메모리 보관(사용자당 마지막 미리보기 하나). 여러 대면 공유 저장소로. 재시작으로 사라지면 규칙 문구로 저장된다 */
    private final Map<Long, Phrased> phrased = new ConcurrentHashMap<>();
    /** 지금 AI 문구를 받는 중인 미리보기(사용자:previewHash). 같은 요청이 겹치면 AI는 한 번만 부른다. ponytail: 서버 한 대 기준 */
    private final Map<String, CompletableFuture<Outcome>> inFlight = new ConcurrentHashMap<>();
    private final TransactionTemplate readTx;
    private final ScheduleRevisionRepository revisions;
    private final ObjectMapper json;

    public ScheduleService(ScheduleRules rules, SubjectService subjects, UserRepository users,
            StudyTaskRepository tasks, NoteService notes, TaskPhraser phraser, Clock clock,
            PlatformTransactionManager txm, ScheduleRevisionRepository revisions, ObjectMapper json) {
        this.revisions = revisions;
        this.json = json;
        this.engine = new ScheduleEngine(rules);
        this.subjects = subjects;
        this.users = users;
        this.tasks = tasks;
        this.notes = notes;
        this.phraser = phraser;
        this.clock = clock;
        this.readTx = new TransactionTemplate(txm);
        this.readTx.setReadOnly(true);
    }

    /** 규칙으로 일정을 계산하고 AI 문구를 붙인다. AI를 못 써도 규칙 문구로 끝난다(저장하지 않음) */
    // 트랜잭션 없음: DB는 짧은 읽기 전용 트랜잭션에서 읽고, AI 호출(사용 기록 INSERT 포함)은 그 밖에서 한다
    public Preview preview(Long userId, Set<TaskKey> exclude) {
        Ctx c = readTx.execute(s -> context(userId, exclude));
        Plan plan = c.plan();
        String hash = hash(plan);
        List<Change> reasons = reasons(c);
        List<Boolean> changed = changedFlags(c);
        Outcome outcome = cached(userId, hash)
                .orElseGet(() -> phraseOnce(userId, hash, plan, changed, phrasingContext(c, reasons)));
        List<PreviewTask> out = new ArrayList<>();
        for (int i = 0; i < plan.tasks().size(); i++) {
            out.add(PreviewTask.of(plan.tasks().get(i), outcome.phrases().get(id(i)), Boolean.TRUE.equals(changed.get(i))));
        }
        RevisionPreview revision = null;
        if (c.revising()) {
            LocalDate since = c.last().map(ScheduleRevision::getPlanStart).orElse(null);
            List<StudyTask> missed = c.existing().stream().filter(t -> Revisions.missed(t, today(), since)).toList();
            revision = new RevisionPreview(reasons, Revisions.summary(reasons), missed.size(),
                    missed.stream().mapToInt(StudyTask::getMinutes).sum(), Revisions.kept(c.existing(), plan.start()),
                    Revisions.diff(c.existing(), plan.tasks(), plan.start()));
        }
        return new Preview(plan.start(), out, plan.days(), plan.shortage(), plan.warnings(), hash, outcome.source(),
                outcome.fallbackCode(), revision);
    }

    /** 플래너 안내용: 마지막으로 수락한 일정 이후 바뀐 것(못 한 항목·시험 날짜·범위 항목·과목·공부 시간) */
    public Status status(Long userId) {
        Ctx c = readTx.execute(s -> context(userId, Set.of()));
        List<Change> reasons = reasons(c);
        return new Status(c.revising(), reasons, reasons.isEmpty() ? null : Revisions.summary(reasons));
    }

    /**
     * AI 문구를 한 번만 받는다. 같은 사용자의 같은 일정 미리보기가 동시에 오면(개발 모드 React StrictMode의 두 번 실행,
     * 버튼 두 번 누르기) 먼저 온 요청만 AI를 부르고 나머지는 그 결과를 기다려 같이 쓴다(크레딧·하루 한도를 두 번 쓰지 않게).
     */
    private Outcome phraseOnce(Long userId, String hash, Plan plan, List<Boolean> changed, List<String> context) {
        String key = userId + ":" + hash;
        CompletableFuture<Outcome> mine = new CompletableFuture<>();
        CompletableFuture<Outcome> running = inFlight.putIfAbsent(key, mine);
        if (running != null) {
            return running.join();
        }
        try {
            Outcome o = phraser.phrase(userId, readTx.execute(s -> lines(userId, plan, changed)), context);
            if (o.ai()) { // 실패는 보관하지 않는다(다음 미리보기에서 다시 시도)
                phrased.put(userId, new Phrased(hash, o, Instant.now(clock)));
            }
            mine.complete(o); // 보관한 뒤에 알린다: 그 사이 새로 온 요청은 보관본을 쓴다
            return o;
        } catch (RuntimeException e) {
            mine.completeExceptionally(e);
            throw e;
        } finally {
            inFlight.remove(key, mine);
        }
    }

    /** 서버가 다시 계산한 결과가 미리보기와 같을 때만 저장한다. 브라우저가 보낸 일정은 믿지 않는다. */
    @Transactional
    public List<StudyTask> accept(Long userId, Set<TaskKey> exclude, String previewHash) {
        Ctx c = context(userId, exclude);
        Plan plan = c.plan();
        if (!hash(plan).equals(previewHash)) {
            throw new ApiException(HttpStatus.CONFLICT, "PREVIEW_STALE", "그사이 일정이 바뀌었어요. 미리보기를 다시 확인해 주세요.");
        }
        List<Change> reasons = reasons(c);
        List<Boolean> changed = changedFlags(c);
        String before = json.writeValueAsString(c.existing().stream().map(SnapTask::of).toList()); // 지우기 전에 남긴다
        Map<String, Phrase> phrases = cached(userId, previewHash).map(Outcome::phrases).orElse(Map.of());
        List<StudyTask> fresh = new ArrayList<>();
        for (int i = 0; i < plan.tasks().size(); i++) {
            fresh.add(new StudyTask(plan.tasks().get(i), phrases.get(id(i)), Boolean.TRUE.equals(changed.get(i))));
        }
        tasks.deleteReplaceable(userId, plan.start());
        tasks.saveAll(fresh);
        List<StudyTask> after = tasks.findAllByUserId(userId);
        // 이력은 수락할 때만 한 줄 추가하고 고치지 않는다(이전 스냅샷 보존)
        revisions.save(new ScheduleRevision(userId, Instant.now(), plan.start(),
                c.revising() ? Revisions.codes(reasons) : "INITIAL",
                c.revising() ? Revisions.summary(reasons) : "처음 만든 일정", before,
                json.writeValueAsString(after.stream().map(SnapTask::of).toList()),
                json.writeValueAsString(Baseline.of(c.input()))));
        phrased.remove(userId);
        return after;
    }

    @Transactional(readOnly = true)
    public List<StudyTask> list(Long userId) {
        return tasks.findAllByUserId(userId);
    }

    @Transactional
    public StudyTask update(Long userId, Long taskId, Boolean done, Boolean locked) {
        StudyTask task = tasks.findByIdAndUserId(taskId, userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TASK_NOT_FOUND", "일정 항목을 찾을 수 없어요."));
        if (done != null) {
            task.setDone(done);
        }
        if (locked != null) {
            if (locked && task.getDate() == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "TASK_NOT_PLACED", "날짜가 없는 항목은 고정할 수 없어요.");
            }
            task.setLocked(locked);
        }
        return task;
    }

    private Ctx context(Long userId, Set<TaskKey> exclude) {
        List<StudyTask> existing = tasks.findAllByUserId(userId);
        Input in = input(userId, exclude, existing);
        return new Ctx(in, engine.plan(in), existing, revisions.findTopByUserIdOrderByIdDesc(userId));
    }

    /** 재조정 사유. 처음 만들 때(저장된 일정 없음)는 비어 있다 */
    private List<Change> reasons(Ctx c) {
        if (!c.revising()) {
            return List.of();
        }
        Baseline prev = c.last().map(r -> readBaseline(r.getBaselineJson())).orElse(null);
        LocalDate since = c.last().map(ScheduleRevision::getPlanStart).orElse(null);
        return Revisions.changes(prev, Baseline.of(c.input()), c.existing(), today(), since);
    }

    /** 항목마다 재조정으로 새로 오거나 옮겨졌는지. 처음 만들 때는 모두 null */
    private static List<Boolean> changedFlags(Ctx c) {
        List<Boolean> out = new ArrayList<>();
        for (Task t : c.plan().tasks()) {
            out.add(c.revising() ? Revisions.changed(t, c.existing()) : null);
        }
        return out;
    }

    /** AI 문구에 함께 보내는 재조정 사유 문장. 사유 없이 직접 다시 조정하면 그 사실만 */
    private static List<String> phrasingContext(Ctx c, List<Change> reasons) {
        if (!c.revising()) {
            return List.of();
        }
        return reasons.isEmpty() ? List.of("직접 다시 조정") : reasons.stream().map(Change::text).toList();
    }

    private Baseline readBaseline(String text) {
        try {
            return json.readValue(text, Baseline.class);
        } catch (JacksonException e) {
            return null; // 읽지 못하면 기준 없이(못 한 항목만) 본다
        }
    }

    private static LocalDate today() {
        return LocalDate.now(SubjectService.ZONE);
    }

    private Input input(Long userId, Set<TaskKey> exclude, List<StudyTask> existingTasks) {
        StudyMinutes m = users.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "NO_ACCOUNT", "다시 로그인해 주세요."))
                .getStudyMinutes();
        Map<DayOfWeek, Integer> week = new EnumMap<>(DayOfWeek.class);
        week.put(DayOfWeek.MONDAY, Objects.requireNonNullElse(m.mon(), 0));
        week.put(DayOfWeek.TUESDAY, Objects.requireNonNullElse(m.tue(), 0));
        week.put(DayOfWeek.WEDNESDAY, Objects.requireNonNullElse(m.wed(), 0));
        week.put(DayOfWeek.THURSDAY, Objects.requireNonNullElse(m.thu(), 0));
        week.put(DayOfWeek.FRIDAY, Objects.requireNonNullElse(m.fri(), 0));
        week.put(DayOfWeek.SATURDAY, Objects.requireNonNullElse(m.sat(), 0));
        week.put(DayOfWeek.SUNDAY, Objects.requireNonNullElse(m.sun(), 0));

        List<SubjectIn> subjectIns = subjects.list(userId).stream()
                .filter(s -> s.getExam() != null)
                .map(s -> {
                    Exam e = s.getExam();
                    List<ItemIn> items = e.getScopeItems().stream()
                            .map(i -> new ItemIn(i.getId(), i.getName(), i.getImportance(), i.getVolume()))
                            .toList();
                    return new SubjectIn(s.getId(), s.getName(), s.getDifficulty(), s.getStudyAmount(), e.getDate(),
                            e.getTime(), e.getWeight(), items);
                })
                .toList();
        List<ScheduleEngine.ExistingTask> existing = existingTasks.stream().map(StudyTask::toExisting).toList();
        return new Input(LocalDateTime.now(SubjectService.ZONE), week, subjectIns, existing,
                exclude == null ? Set.of() : exclude);
    }

    private Optional<Outcome> cached(Long userId, String hash) {
        Phrased p = phrased.get(userId);
        return p != null && p.previewHash().equals(hash) && p.at().plus(PHRASE_TTL).isAfter(Instant.now(clock))
                ? Optional.of(p.outcome()) : Optional.empty();
    }

    /** 미리보기 안의 임시 ID(항목 순서) */
    private static String id(int index) {
        return "T" + (index + 1);
    }

    /** 날짜가 있는 항목만 앞에서부터 max-tasks개를 AI에 보낸다(나머지는 규칙 문구). 메모 원문은 넣지 않는다 */
    private List<Line> lines(Long userId, Plan plan, List<Boolean> changed) {
        Map<Long, String> names = new HashMap<>();
        Map<Long, LocalDate> exams = new HashMap<>();
        Map<Long, Importance> importances = new HashMap<>();
        subjects.list(userId).stream().filter(s -> s.getExam() != null).forEach(s -> {
            names.put(s.getId(), s.getName());
            exams.put(s.getId(), s.getExam().getDate());
            s.getExam().getScopeItems().forEach(i -> importances.put(i.getId(), i.getImportance()));
        });
        Map<Long, MemoAnalysis.Format> formats = notes.confirmedFormats(userId);
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < plan.tasks().size() && lines.size() < phraser.maxTasks(); i++) {
            Task t = plan.tasks().get(i);
            if (t.date() == null) {
                continue;
            }
            Long item = t.scopeItemId();
            lines.add(new Line(id(i), t.date(), ChronoUnit.DAYS.between(t.date(), exams.get(t.subjectId())),
                    t.subjectId(), names.get(t.subjectId()), t.kind(), t.title(), t.minutes(),
                    item == null ? null : importances.get(item), item == null ? null : formats.get(item),
                    changed.get(i)));
        }
        return lines;
    }

    private static String hash(Plan plan) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(plan.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
