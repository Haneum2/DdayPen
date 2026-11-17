package com.ddaypen.schedule;

import com.ddaypen.subject.ExamWeight;
import com.ddaypen.subject.Importance;
import com.ddaypen.subject.Volume;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 규칙 기반 일정 엔진 (docs/schedule-rules.md R1~R13). DB·AI에 의존하지 않는 순수 계산이다:
 * 입력(기준 시각, 요일별 시간, 과목·시험·범위 항목, 기존 항목)을 받아 미리보기 결과를 돌려준다.
 * 처음 만들 때와 재조정(F8) 모두 이 엔진을 쓴다.
 */
public final class ScheduleEngine {

    // ---------- 입력 ----------

    /** items 순서가 범위 순서다. 비어 있으면 "시험 범위 전체" 항목 하나로 계산한다. */
    public record SubjectIn(long id, String name, int difficulty, int studyAmount, LocalDate examDate,
            LocalTime examTime, ExamWeight weight, List<ItemIn> items) {
    }

    public record ItemIn(Long id, String name, Importance importance, Volume volume) {
    }

    /** 이미 저장된 항목. 완료한 분은 남은 분량에서 빼고, 기준일 이후의 완료·고정 항목은 그날 가용 시간에서도 뺀다. */
    public record ExistingTask(long subjectId, Long scopeItemId, TaskKind kind, LocalDate date, int minutes,
            boolean done, boolean locked) {
    }

    /** 빼기 후보를 고를 때 쓰는 열쇠. "범위 전체" 항목은 scopeItemId가 null이다. */
    public record TaskKey(long subjectId, Long scopeItemId, TaskKind kind) {
    }

    public record Input(LocalDateTime now, Map<DayOfWeek, Integer> studyMinutes, List<SubjectIn> subjects,
            List<ExistingTask> existing, Set<TaskKey> exclude) {
    }

    // ---------- 출력 ----------

    public record Reason(String code, String text) {
    }

    /** date가 null이면 시간이 모자라 배치하지 못한 항목이다. */
    public record Task(LocalDate date, long subjectId, Long scopeItemId, TaskKind kind, String title, int minutes,
            Reason reason) {
    }

    public record Day(LocalDate date, int capacity, int planned, int free) {
    }

    public record ExamShortage(long subjectId, LocalDate until, int minutes, int cumulative) {
    }

    public record Candidate(long subjectId, Long scopeItemId, TaskKind kind, String title, int minutes, double score) {
    }

    public record Shortage(int totalMinutes, List<ExamShortage> byExam, List<Candidate> candidates) {
    }

    public record Warning(String code, Long subjectId, LocalDate date) {
    }

    public record Plan(LocalDate start, List<Task> tasks, List<Day> days, Shortage shortage, List<Warning> warnings) {
    }

    private final ScheduleRules r;

    public ScheduleEngine(ScheduleRules rules) {
        this.r = rules;
    }

    /** 고르게 나누기(1차)로 먼저 짜고, 못 넣은 항목이 생기면 빈 시간을 채우는 2차 배정으로 다시 짠다(R8). */
    public Plan plan(Input in) {
        Run first = new Run(in, false);
        if (first.unplacedMinutes() == 0) {
            return first.result();
        }
        return new Run(in, true).result();
    }

    // ---------- 계산 ----------

    private final class Unit {
        final SubjectState s;
        final Long itemId;
        final String name;
        final Importance importance;
        final TaskKind kind;
        final int order;
        final int total;
        int rem;
        int initialRem;

        Unit(SubjectState s, Long itemId, String name, Importance importance, TaskKind kind, int order, int total) {
            this.s = s;
            this.itemId = itemId;
            this.name = name;
            this.importance = importance;
            this.kind = kind;
            this.order = order;
            this.total = total;
            this.rem = total;
        }

        String baseTitle() {
            return kind == TaskKind.FINAL ? "총정리" : name + (kind == TaskKind.LEARN ? " 학습" : " 복습");
        }

        double score() {
            return factor(r.importanceFactors(), importance.ordinal()) * factor(r.weightFactors(), s.in.weight().ordinal())
                    * factor(r.studyAmountFactors(), s.in.studyAmount() - 1)
                    * (kind == TaskKind.LEARN ? r.learnScore() : r.reviewScore());
        }
    }

    private final class SubjectState {
        final SubjectIn in;
        final List<Unit> units = new ArrayList<>(); // R5 순서: 학습 전부 → 복습 전부
        Unit fin; // 총정리. 이미 완료·고정됐으면 null
        boolean finalMoved;
        boolean finalUnplaced;
        boolean imminent;
        boolean wholeScope;
        LocalDate deadline; // 학습·복습 마감일(포함)
        int rank;

        SubjectState(SubjectIn in) {
            this.in = in;
        }

        int remaining() {
            return units.stream().mapToInt(u -> u.rem).sum();
        }

        int unplaced() {
            return remaining() + (finalUnplaced ? fin.total : 0);
        }
    }

    private final class Run {
        final Input in;
        final boolean fill;
        final LocalDate today;
        final LocalDate start;
        final LocalDate end;
        final Map<LocalDate, Integer> capacity = new HashMap<>();
        final Map<LocalDate, Integer> kept = new HashMap<>();
        final Map<LocalDate, Integer> free = new HashMap<>();
        final Map<LocalDate, Integer> avail = new HashMap<>(); // 총정리·고정을 뺀 뒤, 날짜별 몫 계산용
        final Map<LocalDate, LinkedHashMap<Unit, Integer>> alloc = new HashMap<>();
        final List<SubjectState> subjects = new ArrayList<>(); // 시험이 남은 과목, 시험이 빠른 순
        final List<Warning> warnings = new ArrayList<>();

        Run(Input in, boolean fill) {
            this.in = in;
            this.fill = fill;
            this.today = in.now().toLocalDate();
            boolean includeToday = in.now().getHour() < r.todayCutoffHour(); // R2
            this.start = includeToday ? today : today.plusDays(1);

            for (SubjectIn s : in.subjects()) {
                if (s.examDate() != null && s.examDate().isAfter(start)) {
                    subjects.add(new SubjectState(s));
                }
            }
            subjects.sort(Comparator.comparing((SubjectState s) -> s.in.examDate())
                    .thenComparing(s -> s.in.examTime(), Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(s -> -s.in.weight().ordinal())
                    .thenComparing(s -> s.in.id()));
            for (int i = 0; i < subjects.size(); i++) {
                subjects.get(i).rank = i;
            }
            this.end = subjects.stream().map(s -> s.in.examDate()).max(Comparator.naturalOrder()).orElse(start);

            buildCapacity(includeToday);
            subjects.forEach(this::buildUnits);
            placeFinals();
            avail.putAll(free);
            for (LocalDate d = start; d.isBefore(end); d = d.plusDays(1)) {
                allocateDay(d);
            }
        }

        // R1·R2·R7-4·R11: 날짜별 가용 시간
        void buildCapacity(boolean includeToday) {
            Set<LocalDate> examDays = new java.util.HashSet<>();
            in.subjects().forEach(s -> examDays.add(s.examDate()));
            for (ExistingTask t : in.existing()) {
                if (isKept(t)) {
                    kept.merge(t.date(), t.minutes(), Integer::sum);
                }
            }
            for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
                int study = in.studyMinutes().getOrDefault(d.getDayOfWeek(), 0);
                int cap = floorSlot(study * (1 - r.bufferRatio()));
                if (includeToday && d.equals(today)) {
                    LocalTime now = in.now().toLocalTime();
                    int untilCutoff = r.todayCutoffHour() * 60 - (now.getHour() * 60 + now.getMinute());
                    cap = Math.min(cap, floorSlot(untilCutoff));
                }
                if (examDays.contains(d)) {
                    cap = floorSlot(cap * r.examDayRatio());
                }
                capacity.put(d, cap);
                int left = cap - kept.getOrDefault(d, 0);
                if (left < 0) {
                    warnings.add(new Warning("LOCKED_OVER_CAPACITY", null, d));
                    left = 0;
                }
                free.put(d, left);
            }
        }

        boolean isKept(ExistingTask t) {
            return t.date() != null && !t.date().isBefore(start) && (t.done() || t.locked());
        }

        // R4·R5·R6·R11·R12: 항목별 필요 시간과 남은 분량
        void buildUnits(SubjectState s) {
            SubjectIn in = s.in;
            double subjectFactor = factor(r.difficultyFactors(), in.difficulty() - 1)
                    * factor(r.studyAmountFactors(), in.studyAmount() - 1)
                    * factor(r.weightFactors(), in.weight().ordinal());
            List<ItemIn> items = in.items();
            List<Integer> base = new ArrayList<>();
            if (items.isEmpty()) {
                s.wholeScope = true;
                warnings.add(new Warning("NO_SCOPE_ITEMS", in.id(), null));
                items = List.of(new ItemIn(null, "시험 범위 전체", Importance.NORMAL, Volume.NORMAL));
                base.add(r.wholeScopeMin());
            } else {
                items.forEach(i -> base.add(r.itemBaseMin()));
            }

            List<Unit> learns = new ArrayList<>();
            List<Unit> reviews = new ArrayList<>();
            int learnTotal = 0;
            for (int i = 0; i < items.size(); i++) {
                ItemIn item = items.get(i);
                int learn = Math.max(r.minTask(), roundSlot(base.get(i) * factor(r.volumeFactors(), item.volume().ordinal())
                        * factor(r.importanceFactors(), item.importance().ordinal()) * subjectFactor));
                int review = Math.max(r.minTask(), roundSlot(learn * r.reviewRatio()));
                if (!excluded(in.id(), item.id(), TaskKind.LEARN)) {
                    learns.add(new Unit(s, item.id(), item.name(), item.importance(), TaskKind.LEARN, i, learn));
                    learnTotal += learn;
                }
                if (!excluded(in.id(), item.id(), TaskKind.REVIEW)) {
                    reviews.add(new Unit(s, item.id(), item.name(), item.importance(), TaskKind.REVIEW, i, review));
                }
            }
            s.units.addAll(learns);
            s.units.addAll(reviews);
            int fin = Math.min(r.finalMax(), Math.max(r.finalMin(), roundSlot(learnTotal * r.finalRatio())));
            s.fin = new Unit(s, null, "총정리", Importance.NORMAL, TaskKind.FINAL, Integer.MAX_VALUE, fin);

            for (ExistingTask t : in().existing()) {
                if (t.subjectId() != in.id() || !(t.done() || isKept(t))) {
                    continue;
                }
                if (t.kind() == TaskKind.FINAL) {
                    s.fin = null; // 이미 했거나 고정한 총정리는 다시 넣지 않는다
                    continue;
                }
                for (Unit u : s.units) {
                    if (u.kind == t.kind() && java.util.Objects.equals(u.itemId, t.scopeItemId())) {
                        u.rem = Math.max(0, u.rem - t.minutes());
                    }
                }
            }
            s.units.forEach(u -> u.initialRem = u.rem);
        }

        Input in() {
            return in;
        }

        boolean excluded(long subjectId, Long itemId, TaskKind kind) {
            return in.exclude() != null && in.exclude().contains(new TaskKey(subjectId, itemId, kind));
        }

        // R7·R10·R13: 총정리 자리를 먼저 잡는다(시험이 빠른 순)
        void placeFinals() {
            for (SubjectState s : subjects) {
                long daysLeft = ChronoUnit.DAYS.between(start, s.in.examDate());
                LocalDate eve = s.in.examDate().minusDays(1);
                if (daysLeft <= r.imminentDays()) {
                    placeImminent(s);
                    continue;
                }
                s.deadline = eve.minusDays(1);
                if (s.fin == null) {
                    continue;
                }
                for (LocalDate d = eve; !d.isBefore(start); d = d.minusDays(1)) {
                    if (free.get(d) >= s.fin.total) {
                        put(d, s.fin, s.fin.total);
                        s.finalMoved = !d.equals(eve);
                        if (s.finalMoved) {
                            warnings.add(new Warning("EVE_MOVED", s.in.id(), d));
                            s.deadline = d; // 같은 날 총정리 앞에 학습을 넣을 수 있다
                        }
                        break;
                    }
                }
                if (s.fin.rem > 0) {
                    s.finalUnplaced = true;
                }
            }
        }

        /** R10: 내일 시험이면 오늘 총정리와 중요도 높은 항목의 복습만 제안한다. */
        void placeImminent(SubjectState s) {
            s.imminent = true;
            warnings.add(new Warning("IMMINENT", s.in.id(), null));
            if (s.fin != null && free.get(start) >= s.fin.total) {
                put(start, s.fin, s.fin.total);
            }
            List<Unit> high = s.units.stream()
                    .filter(u -> u.kind == TaskKind.REVIEW && u.importance == Importance.HIGH && u.rem > 0)
                    .sorted(Comparator.comparingDouble(Unit::score).reversed().thenComparingInt(u -> u.order))
                    .toList();
            for (Unit u : high) {
                if (free.get(start) >= u.rem) {
                    put(start, u, u.rem);
                }
            }
            s.units.forEach(u -> u.rem = 0); // 나머지는 일정으로 만들지 않는다(부족분에도 넣지 않음)
            s.fin = s.fin != null && s.fin.rem == 0 ? s.fin : null;
        }

        // R8: 날짜별 몫
        void allocateDay(LocalDate d) {
            List<SubjectState> order = subjects.stream()
                    .filter(s -> !s.imminent && !d.isAfter(s.deadline) && s.remaining() > 0)
                    .sorted(Comparator.comparing((SubjectState s) -> s.deadline)
                            .thenComparing(s -> -s.in.weight().ordinal())
                            .thenComparing(s -> s.rank))
                    .toList();
            int capLeft = free.get(d);
            int availToday = avail.get(d);
            for (SubjectState s : order) {
                if (capLeft <= 0 || availToday <= 0) {
                    break;
                }
                long sum = 0;
                for (LocalDate x = d; !x.isAfter(s.deadline); x = x.plusDays(1)) {
                    sum += avail.get(x);
                }
                long share = ceilDiv((long) s.remaining() * availToday, sum * r.slot()) * r.slot();
                capLeft = cut(s, d, (int) Math.min(share, capLeft), capLeft);
            }
            if (fill) {
                for (SubjectState s : order) {
                    if (capLeft <= 0) {
                        break;
                    }
                    capLeft = cut(s, d, capLeft, capLeft);
                }
            }
            free.put(d, capLeft);
        }

        /** 배정된 분량을 과목 순서대로 항목에 채운다. 남은 그날 시간을 돌려준다. */
        int cut(SubjectState s, LocalDate d, int budget, int capLeft) {
            for (Unit u : s.units) {
                if (budget <= 0) {
                    break;
                }
                if (u.rem == 0) {
                    continue;
                }
                int piece = Math.min(budget, u.rem);
                int after = u.rem - piece;
                if (after > 0 && after < r.minTask() && u.rem <= capLeft) {
                    piece = u.rem; // 30분 미만 꼬리는 오늘 함께 끝낸다
                }
                boolean continuing = alloc.containsKey(d) && alloc.get(d).containsKey(u);
                if (piece < r.minTask() && piece < u.rem && !continuing) {
                    break; // 30분 미만으로는 새 항목을 시작하지 않는다(순서는 건너뛰지 않음)
                }
                put(d, u, piece);
                budget -= piece;
                capLeft -= piece;
            }
            return capLeft;
        }

        void put(LocalDate d, Unit u, int minutes) {
            alloc.computeIfAbsent(d, k -> new LinkedHashMap<>()).merge(u, minutes, Integer::sum);
            u.rem -= minutes;
            if (u.kind == TaskKind.FINAL || u.s.imminent) {
                free.put(d, free.get(d) - minutes);
            }
        }

        int unplacedMinutes() {
            return subjects.stream().mapToInt(SubjectState::unplaced).sum();
        }

        // ---------- 결과 만들기 ----------

        Plan result() {
            record Piece(LocalDate date, Unit unit, int minutes) {
            }
            List<Piece> pieces = new ArrayList<>();
            List<Day> days = new ArrayList<>();
            for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
                Map<Unit, Integer> day = alloc.getOrDefault(d, new LinkedHashMap<>());
                int planned = kept.getOrDefault(d, 0);
                List<Map.Entry<Unit, Integer>> entries = new ArrayList<>(day.entrySet());
                entries.sort(Comparator.comparingInt((Map.Entry<Unit, Integer> e) -> dayGroup(e.getKey()))
                        .thenComparingInt(e -> e.getKey().s.rank)
                        .thenComparingInt(e -> e.getKey().kind == TaskKind.FINAL ? 1 : 0)
                        .thenComparingInt(e -> e.getKey().kind.ordinal())
                        .thenComparingInt(e -> e.getKey().order));
                for (Map.Entry<Unit, Integer> e : entries) {
                    planned += e.getValue();
                    for (int m : split(e.getValue())) {
                        pieces.add(new Piece(d, e.getKey(), m));
                    }
                }
                int cap = capacity.get(d);
                days.add(new Day(d, cap, planned, Math.max(0, cap - planned)));
            }

            Map<Unit, Integer> count = new HashMap<>();
            pieces.forEach(p -> count.merge(p.unit(), 1, Integer::sum));
            Map<Unit, Integer> seen = new HashMap<>();
            List<Task> tasks = new ArrayList<>();
            for (Piece p : pieces) {
                Unit u = p.unit();
                int n = count.get(u);
                int i = seen.merge(u, 1, Integer::sum);
                String title = u.baseTitle() + (n > 1 ? " (" + i + "/" + n + ")" : "");
                tasks.add(new Task(p.date(), u.s.in.id(), u.itemId, u.kind, title, p.minutes(), reason(u, p.date())));
            }

            // 배치하지 못한 항목: 지우지 않고 날짜 없이 남긴다(R9)
            for (SubjectState s : subjects) {
                List<Unit> left = new ArrayList<>(s.units);
                if (s.finalUnplaced) {
                    left.add(s.fin);
                }
                for (Unit u : left) {
                    if (u.rem > 0) {
                        String title = u.baseTitle() + (count.containsKey(u) ? " (나머지)" : "");
                        tasks.add(new Task(null, s.in.id(), u.itemId, u.kind, title, u.rem,
                                new Reason("UNPLACED", "시간이 모자라 아직 날짜를 정하지 못했어요")));
                    }
                }
            }
            return new Plan(start, tasks, days, shortage(), warnings);
        }

        /** 하루 안의 순서: 내일 시험 과목의 총정리 → 시험이 가까운 과목부터 → 과목 안에서는 R5 순서 */
        int dayGroup(Unit u) {
            return u.kind == TaskKind.FINAL && !u.s.finalMoved ? 0 : 1;
        }

        Reason reason(Unit u, LocalDate d) {
            long dday = ChronoUnit.DAYS.between(d, u.s.in.examDate());
            if (u.s.imminent) {
                return new Reason("IMMINENT", u.kind == TaskKind.FINAL ? "내일 시험 · 총정리" : "내일 시험 · 중요도 높음");
            }
            if (u.kind == TaskKind.FINAL) {
                return u.s.finalMoved
                        ? new Reason("FINAL_MOVED", "D-" + dday + " · 전날 공부 시간이 없어 앞당김")
                        : new Reason("FINAL", "D-" + dday + " · 시험 전날 총정리");
            }
            String scope = u.s.wholeScope ? "범위 전체" : "중요도 " + importanceLabel(u.importance);
            return new Reason("PACE", "D-" + dday + " · " + scope + " · 학습량 " + studyLabel(u.s.in.studyAmount()));
        }

        // R9: 부족분과 빼기 후보
        Shortage shortage() {
            List<SubjectState> normal = subjects.stream().filter(s -> !s.imminent).toList();
            int total = normal.stream().mapToInt(SubjectState::unplaced).sum();
            if (total == 0) {
                return null;
            }
            List<ExamShortage> byExam = new ArrayList<>();
            List<Candidate> candidates = new ArrayList<>();
            List<Unit> pool = new ArrayList<>();
            int cumulative = 0;
            int chosen = 0;
            for (SubjectState s : normal) {
                cumulative += s.unplaced();
                byExam.add(new ExamShortage(s.in.id(), s.in.examDate(), s.unplaced(), cumulative));
                s.units.stream().filter(u -> u.initialRem > 0).forEach(pool::add);
                pool.sort(Comparator.comparingDouble((Unit u) -> round2(u.score()))
                        .thenComparing(u -> -u.order)
                        .thenComparing(u -> -u.s.rank));
                while (chosen < cumulative && !pool.isEmpty()) {
                    Unit u = pool.remove(0);
                    chosen += u.initialRem;
                    candidates.add(new Candidate(u.s.in.id(), u.itemId, u.kind, u.baseTitle(), u.initialRem,
                            round2(u.score())));
                }
            }
            return new Shortage(total, byExam, candidates);
        }
    }

    // ---------- 숫자 도우미 (모든 분은 SLOT 단위) ----------

    private static final double EPS = 1e-9;

    private int floorSlot(double minutes) {
        return Math.max(0, (int) Math.floor(minutes / r.slot() + EPS) * r.slot());
    }

    private int roundSlot(double minutes) {
        return (int) Math.floor(minutes / r.slot() + 0.5 + EPS) * r.slot();
    }

    private static long ceilDiv(long a, long b) {
        return (a + b - 1) / b;
    }

    /** MAX_TASK를 넘으면 고르게 나눈다: 150 → 80 + 70 */
    private List<Integer> split(int minutes) {
        int n = (minutes + r.maxTask() - 1) / r.maxTask();
        int slots = minutes / r.slot();
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add((slots / n + (i < slots % n ? 1 : 0)) * r.slot());
        }
        return out;
    }

    private static double factor(List<Double> factors, int index) {
        return factors.get(index);
    }

    private static double round2(double v) {
        return Math.round(v * 100) / 100.0;
    }

    static String importanceLabel(Importance i) {
        return switch (i) {
            case HIGH -> "높음";
            case NORMAL -> "보통";
            case UNSURE -> "확실하지 않음";
        };
    }

    static String studyLabel(int studyAmount) {
        return studyAmount <= 2 ? "적음" : studyAmount == 3 ? "보통" : "많음";
    }
}
