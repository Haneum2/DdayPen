package com.ddaypen.schedule;

import com.ddaypen.common.ApiException;
import com.ddaypen.schedule.ScheduleEngine.Day;
import com.ddaypen.schedule.ScheduleEngine.Input;
import com.ddaypen.schedule.ScheduleEngine.ItemIn;
import com.ddaypen.schedule.ScheduleEngine.Plan;
import com.ddaypen.schedule.ScheduleEngine.Shortage;
import com.ddaypen.schedule.ScheduleEngine.SubjectIn;
import com.ddaypen.schedule.ScheduleEngine.Task;
import com.ddaypen.schedule.ScheduleEngine.TaskKey;
import com.ddaypen.schedule.ScheduleEngine.Warning;
import com.ddaypen.subject.Exam;
import com.ddaypen.subject.SubjectService;
import com.ddaypen.user.ProfileController.StudyMinutes;
import com.ddaypen.user.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** DB에서 입력을 모아 엔진을 돌리고, 사용자가 수락하면 저장한다. */
@Service
public class ScheduleService {

    /** 미리보기 결과. previewHash로 수락할 때 본 것과 같은 일정인지 확인한다. */
    public record Preview(LocalDate start, List<Task> tasks, List<Day> days, Shortage shortage,
            List<Warning> warnings, String previewHash) {
    }

    private final ScheduleEngine engine;
    private final SubjectService subjects;
    private final UserRepository users;
    private final StudyTaskRepository tasks;

    public ScheduleService(ScheduleRules rules, SubjectService subjects, UserRepository users,
            StudyTaskRepository tasks) {
        this.engine = new ScheduleEngine(rules);
        this.subjects = subjects;
        this.users = users;
        this.tasks = tasks;
    }

    @Transactional(readOnly = true)
    public Preview preview(Long userId, Set<TaskKey> exclude) {
        Plan plan = compute(userId, exclude);
        return new Preview(plan.start(), plan.tasks(), plan.days(), plan.shortage(), plan.warnings(), hash(plan));
    }

    /** 서버가 다시 계산한 결과가 미리보기와 같을 때만 저장한다. 브라우저가 보낸 일정은 믿지 않는다. */
    @Transactional
    public List<StudyTask> accept(Long userId, Set<TaskKey> exclude, String previewHash) {
        Plan plan = compute(userId, exclude);
        if (!hash(plan).equals(previewHash)) {
            throw new ApiException(HttpStatus.CONFLICT, "PREVIEW_STALE", "그사이 일정이 바뀌었어요. 미리보기를 다시 확인해 주세요.");
        }
        tasks.deleteReplaceable(userId, plan.start());
        tasks.saveAll(plan.tasks().stream().map(StudyTask::new).toList());
        return tasks.findAllByUserId(userId);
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

    private Plan compute(Long userId, Set<TaskKey> exclude) {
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
        List<ScheduleEngine.ExistingTask> existing = tasks.findAllByUserId(userId).stream()
                .map(StudyTask::toExisting).toList();
        return engine.plan(new Input(LocalDateTime.now(SubjectService.ZONE), week, subjectIns, existing,
                exclude == null ? Set.of() : exclude));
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
