package com.ddaypen.schedule;

import com.ddaypen.schedule.ScheduleEngine.Input;
import com.ddaypen.schedule.ScheduleEngine.Task;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * 재조정(F8)의 순수 계산: 무엇이 바뀌었는지(트리거), 요약 문장, 변경 전·후 비교. DB·AI를 쓰지 않는다.
 * 배치 계산은 하지 않는다: 일정은 언제나 ScheduleEngine이 만든다.
 */
public final class Revisions {

    private Revisions() {
    }

    /** 스냅샷·비교에 쓰는 일정 항목 한 줄 */
    public record SnapTask(LocalDate date, long subjectId, Long scopeItemId, TaskKind kind, String title, int minutes,
            boolean done, boolean locked) {

        static SnapTask of(StudyTask t) {
            return new SnapTask(t.getDate(), t.getSubjectId(), t.getScopeItemId(), t.getKind(), t.getTitle(),
                    t.getMinutes(), t.isDone(), t.isLocked());
        }

        static SnapTask of(Task t) {
            return new SnapTask(t.date(), t.subjectId(), t.scopeItemId(), t.kind(), t.title(), t.minutes(), false, false);
        }

        /** 같은 내용인지 비교할 때 쓰는 값(완료·고정 여부는 빼고) */
        String content() {
            return subjectId + ":" + scopeItemId + ":" + kind + ":" + title + ":" + minutes;
        }
    }

    /** 수락할 때의 입력. 다음 변경 감지의 기준이다 */
    public record Baseline(Map<DayOfWeek, Integer> week, Map<Long, BaseSubject> subjects) {

        static Baseline of(Input in) {
            Map<Long, BaseSubject> subjects = new TreeMap<>();
            in.subjects().forEach(s -> subjects.put(s.id(), new BaseSubject(s.name(), s.examDate(),
                    s.items().stream().map(ScheduleEngine.ItemIn::id).filter(Objects::nonNull).sorted().toList())));
            return new Baseline(new TreeMap<>(in.studyMinutes()), subjects);
        }
    }

    public record BaseSubject(String name, LocalDate examDate, List<Long> items) {
    }

    /** 재조정 사유 하나. text는 화면·요약에 그대로 쓰는 규칙 문장 조각 */
    public record Change(String code, Long subjectId, String text) {
    }

    /** 바뀐 날 하나의 변경 전·후. date가 null이면 "날짜 없음"(시간이 모자라 배치 못 한 항목) */
    public record DayDiff(LocalDate date, List<SnapTask> before, List<SnapTask> after) {
    }

    /**
     * 미리보기에 붙는 비교. missed: 지난 날 못 해서 다시 나누는 항목, kept: 그대로 두는 완료·고정 항목(오늘 이후),
     * days: 바뀐 날만
     */
    public record RevisionPreview(List<Change> reasons, String summary, int missedCount, int missedMinutes,
            int keptCount, List<DayDiff> days) {
    }

    /**
     * 마지막 수락(prev, 없으면 null) 이후 바뀐 것. 순서: 못 한 항목 → 과목별(추가·삭제, 시험 날짜, 범위 항목) → 공부 시간.
     * since: 마지막 재조정이 다시 나눈 첫날. 그 전 날짜의 못 한 항목은 이미 반영됐으므로 다시 세지 않는다.
     */
    static List<Change> changes(Baseline prev, Baseline now, List<StudyTask> existing, LocalDate today, LocalDate since) {
        List<Change> out = new ArrayList<>();
        int missedCount = 0;
        int missedMinutes = 0;
        for (StudyTask t : existing) {
            if (missed(t, today, since)) {
                missedCount++;
                missedMinutes += t.getMinutes();
            }
        }
        if (missedCount > 0) {
            out.add(new Change("MISSED", null, "지난 날 못 한 " + missedCount + "개(" + missedMinutes + "분)"));
        }
        if (prev == null) {
            return out; // 기준이 없으면(이 기능 전에 만든 일정) 못 한 항목만 본다
        }
        Set<Long> ids = new TreeSet<>(prev.subjects().keySet());
        ids.addAll(now.subjects().keySet());
        for (Long id : ids) {
            BaseSubject before = prev.subjects().get(id);
            BaseSubject after = now.subjects().get(id);
            if (before == null) {
                out.add(new Change("SUBJECT", id, after.name() + " 과목 추가"));
            } else if (after == null) {
                out.add(new Change("SUBJECT", id, before.name() + " 과목 삭제"));
            } else {
                if (!Objects.equals(before.examDate(), after.examDate())) {
                    out.add(new Change("EXAM_DATE", id, after.name() + " 시험 날짜 " + md(before.examDate()) + " → "
                            + md(after.examDate())));
                }
                Set<Long> added = new HashSet<>(after.items());
                before.items().forEach(added::remove);
                Set<Long> removed = new HashSet<>(before.items());
                after.items().forEach(removed::remove);
                if (!added.isEmpty() || !removed.isEmpty()) {
                    List<String> parts = new ArrayList<>();
                    if (!added.isEmpty()) {
                        parts.add("추가 " + added.size() + "개");
                    }
                    if (!removed.isEmpty()) {
                        parts.add("삭제 " + removed.size() + "개");
                    }
                    out.add(new Change("SCOPE", id, after.name() + " 범위 항목 " + String.join("·", parts)));
                }
            }
        }
        if (!prev.week().equals(now.week())) {
            out.add(new Change("STUDY_TIME", null, "공부 가능 시간 변경"));
        }
        return out;
    }

    /** 지난 날짜에 못 한 항목(추가 복습은 다시 넣지 않으므로 뺀다, 규칙 문서 R12) */
    static boolean missed(StudyTask t, LocalDate today, LocalDate since) {
        return t.getDate() != null && t.getDate().isBefore(today) && !t.isDone()
                && !"EXTRA_REVIEW".equals(t.getReasonCode()) && (since == null || !t.getDate().isBefore(since));
    }

    static String summary(List<Change> reasons) {
        return reasons.isEmpty() ? "직접 다시 조정" : String.join(" · ", reasons.stream().map(Change::text).toList());
    }

    static String codes(List<Change> reasons) {
        return reasons.isEmpty() ? "REQUEST"
                : String.join(",", reasons.stream().map(Change::code).distinct().toList());
    }

    /**
     * 바뀐 날만 돌려준다. 변경 전: 기준일(start) 이후·날짜 없음의 저장된 항목 전체. 변경 후: 그중 그대로 남는 완료·고정 항목 + 새 일정.
     * 지난 날짜는 바뀌지 않으므로 비교하지 않는다.
     */
    static List<DayDiff> diff(List<StudyTask> existing, List<Task> planned, LocalDate start) {
        Map<LocalDate, List<SnapTask>> before = new LinkedHashMap<>();
        Map<LocalDate, List<SnapTask>> after = new LinkedHashMap<>();
        for (StudyTask t : existing) {
            if (inRange(t.getDate(), start)) {
                SnapTask s = SnapTask.of(t);
                before.computeIfAbsent(t.getDate(), d -> new ArrayList<>()).add(s);
                if (t.isDone() || t.isLocked()) {
                    after.computeIfAbsent(t.getDate(), d -> new ArrayList<>()).add(s);
                }
            }
        }
        planned.forEach(t -> after.computeIfAbsent(t.date(), d -> new ArrayList<>()).add(SnapTask.of(t)));

        Set<LocalDate> dates = new TreeSet<>(Comparator.nullsLast(Comparator.naturalOrder()));
        before.keySet().forEach(dates::add);
        after.keySet().forEach(dates::add);
        List<DayDiff> out = new ArrayList<>();
        for (LocalDate d : dates) {
            List<SnapTask> b = before.getOrDefault(d, List.of());
            List<SnapTask> a = after.getOrDefault(d, List.of());
            if (!contents(b).equals(contents(a))) {
                out.add(new DayDiff(d, b, a));
            }
        }
        return out;
    }

    /** 새 일정 항목이 변경 전에도 같은 날 같은 내용으로 있었으면 false(그대로), 없었으면 true(새로 오거나 옮겨짐) */
    static boolean changed(Task t, List<StudyTask> existing) {
        String content = SnapTask.of(t).content();
        return existing.stream().noneMatch(e -> !e.isDone() && Objects.equals(e.getDate(), t.date())
                && SnapTask.of(e).content().equals(content));
    }

    static int kept(List<StudyTask> existing, LocalDate start) {
        return (int) existing.stream().filter(t -> inRange(t.getDate(), start) && (t.isDone() || t.isLocked())).count();
    }

    private static boolean inRange(LocalDate date, LocalDate start) {
        return date == null || !date.isBefore(start);
    }

    private static List<String> contents(List<SnapTask> tasks) {
        return tasks.stream().map(SnapTask::content).sorted().toList();
    }

    private static String md(LocalDate d) {
        return d == null ? "없음" : d.getMonthValue() + "/" + d.getDayOfMonth();
    }
}
