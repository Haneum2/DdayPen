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

    /**
     * 이미 저장된 항목. 완료한 분은 남은 분량에서 빼고, 기준일 이후의 완료·고정 항목은 그날 가용 시간에서도 뺀다.
     * extra: 추가 복습(R14). 기본 복습 분량에서 빼지 않고 추가 복습 횟수에 센다.
     */
    public record ExistingTask(long subjectId, Long scopeItemId, TaskKind kind, LocalDate date, int minutes,
            boolean done, boolean locked, boolean extra) {

        public ExistingTask(long subjectId, Long scopeItemId, TaskKind kind, LocalDate date, int minutes,
                boolean done, boolean locked) {
            this(subjectId, scopeItemId, kind, date, minutes, done, locked, false);
        }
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

    /** 과목마다 남은 날을 학습·복습·여유·총정리 구간으로 나누고, 구간 안에서 고르게 나눈다(R8). */
    public Plan plan(Input in) {
        return new Run(in).result();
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
        int extraNo; // R14 추가 복습이면 회차(1부터), 아니면 0
        int extraOf;
        int extraGap; // 학습 며칠 뒤인지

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
            if (extraNo > 0) {
                return name + " 추가 복습 (" + extraNo + "/" + extraOf + ")";
            }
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
        Unit fin; // 총정리. 이미 완료·고정됐으면 null. rem이 남으면 배치 못 한 분
        boolean finalMoved;
        boolean imminent;
        boolean wholeScope;
        int rank;
        // R8 구간 (가용 시간이 있는 날만, 앞날부터)
        boolean shortMode; // R8-5: 짧은 기간이면 학습·복습을 한 구간(learnDays)으로
        List<LocalDate> window = List.of();
        List<LocalDate> learnDays = List.of();
        List<LocalDate> reviewDays = List.of();
        List<LocalDate> slackDays = List.of();
        List<LocalDate> finalDays = List.of();
        Set<LocalDate> learnSel = Set.of(); // R8-4: 실제로 분량을 넣을 날
        Set<LocalDate> reviewSel = Set.of();
        LocalDate workEnd; // 학습·복습을 넣을 수 있는 마지막 날. null이면 공부할 날이 없다

        SubjectState(SubjectIn in) {
            this.in = in;
        }

        int remaining() {
            return units.stream().mapToInt(u -> u.rem).sum();
        }

        int remaining(TaskKind kind) {
            return units.stream().filter(u -> u.kind == kind).mapToInt(u -> u.rem).sum();
        }

        int unplaced() {
            return remaining() + (fin != null && !imminent ? fin.rem : 0);
        }
    }

    private final class Run {
        final Input in;
        final LocalDate today;
        final LocalDate start;
        final LocalDate end;
        final Map<LocalDate, Integer> capacity = new HashMap<>();
        final Map<LocalDate, Integer> kept = new HashMap<>();
        final Map<LocalDate, Integer> free = new HashMap<>();
        final Map<LocalDate, Integer> base = new HashMap<>(); // 고정·완료를 뺀 가용, 구간 나누기용
        final Map<LocalDate, LinkedHashMap<Unit, Integer>> alloc = new HashMap<>();
        final List<SubjectState> subjects = new ArrayList<>(); // 시험이 남은 과목, 시험이 빠른 순
        final List<Warning> warnings = new ArrayList<>();

        Run(Input in) {
            this.in = in;
            this.today = in.now().toLocalDate();
            boolean includeToday = in.now().getHour() < r.todayCutoffHour(); // R2
            this.start = includeToday ? today : today.plusDays(1);

            for (SubjectIn s : in.subjects()) {
                if (s.examDate() != null && s.examDate().isAfter(start)) {
                    subjects.add(new SubjectState(s));
                } else if (s.examDate() != null && !s.examDate().isBefore(today)) {
                    // R10-3: 오늘 시험이거나 22시 이후에 만든 내일 시험: 넣을 날이 없다. 조용히 건너뛰지 않고 알린다
                    warnings.add(new Warning("EXAM_TOO_SOON", s.id(), s.examDate()));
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
            base.putAll(free);
            placeFinals();
            for (LocalDate d = start; d.isBefore(end); d = d.plusDays(1)) {
                allocateDay(d);
            }
            placeExtraReviews();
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
                if (t.subjectId() != in.id() || t.extra() || !(t.done() || isKept(t))) {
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

        // R7·R8·R10·R13: 과목마다 구간을 나누고 총정리 자리를 먼저 잡는다(시험이 빠른 순)
        void placeFinals() {
            for (SubjectState s : subjects) {
                if (ChronoUnit.DAYS.between(start, s.in.examDate()) <= r.imminentDays()) {
                    placeImminent(s);
                    continue;
                }
                splitPhases(s);
                if (s.fin != null) {
                    placeFinal(s);
                }
            }
        }

        /** R8-1: 오늘부터 시험 전날까지 가용 시간이 있는 날을 [학습][복습][여유][총정리] 구간으로 나눈다. */
        void splitPhases(SubjectState s) {
            List<LocalDate> w = new ArrayList<>();
            for (LocalDate d = start; d.isBefore(s.in.examDate()); d = d.plusDays(1)) {
                if (base.get(d) > 0) {
                    w.add(d);
                }
            }
            s.window = w;
            int n = w.size();
            if (n == 0) {
                return; // 공부할 날이 없다: 필요 시간 전부가 부족분(R3·R9)
            }
            int learn = s.remaining(TaskKind.LEARN);
            int review = s.remaining(TaskKind.REVIEW);
            if (n <= r.shortWindowDays()) { // R8-5: 구간·여유일 없이 학습 → 복습, 총정리는 마지막 날
                s.shortMode = true;
                s.learnDays = w;
                s.finalDays = w.subList(n - 1, n);
                s.learnSel = select(w, learn + review);
                s.workEnd = w.get(n - 1);
                return;
            }
            int f = Math.max(1, (int) Math.round(n * r.finalPhaseRatio()));
            int b = (int) Math.floor(n * r.slackPhaseRatio() + EPS);
            int rv = Math.max(1, (int) Math.round(n * r.reviewPhaseRatio()));
            while (n - f - b - rv < 1 && b > 0) {
                b--;
            }
            while (n - f - b - rv < 1 && rv > 1) {
                rv--;
            }
            int l = n - f - b - rv;
            if (ChronoUnit.DAYS.between(start, s.in.examDate()) >= r.longTermDays()) {
                // R14-6: 시험까지 오래 남았으면 학습은 앞쪽에서 끝내고 그 날들을 복습 구간에 준다
                int shorter = Math.max(1, (int) Math.round(n * r.longTermLearnPhaseRatio()));
                if (shorter < l) {
                    rv += l - shorter;
                    l = shorter;
                }
            }
            s.learnDays = w.subList(0, l);
            // 학습을 이미 다 했으면(재조정) 학습 구간 날도 복습이 쓴다
            s.reviewDays = learn == 0 ? w.subList(0, l + rv) : w.subList(l, l + rv);
            s.slackDays = w.subList(l + rv, l + rv + b);
            s.finalDays = w.subList(n - f, n);
            s.learnSel = select(s.learnDays, learn);
            s.reviewSel = select(s.reviewDays, review);
            s.workEnd = w.get(n - 1); // 총정리 구간은 밀린 분량이 있을 때만(마지막 수단)
        }

        /** R8-4: 하루 몫이 MIN_TASK보다 작아지면 k = 분량 ÷ MIN_TASK 일만 구간 안에 고르게 띄워 고른다. */
        Set<LocalDate> select(List<LocalDate> days, int total) {
            Set<LocalDate> sel = new java.util.HashSet<>();
            int m = days.size();
            if (m == 0 || total <= 0) {
                return sel;
            }
            int k = Math.max(1, Math.min(m, total / minUnit(days)));
            for (int i = 0; i < k; i++) {
                sel.add(days.get((int) Math.floor((i + 0.5) * m / k)));
            }
            return sel;
        }

        /** R6·R7: 총정리를 MIN_TASK 이상 조각으로 나눠 총정리 구간의 끝(시험 전날)부터 거꾸로 놓는다. */
        void placeFinal(SubjectState s) {
            List<LocalDate> fd = s.finalDays;
            if (fd.isEmpty()) {
                return; // fin.rem 그대로 = 부족분
            }
            int k = Math.max(1, Math.min(fd.size(), s.fin.total / minUnit(fd)));
            List<Integer> parts = evenParts(s.fin.total, k);
            for (int i = 0; i < k; i++) {
                int part = parts.get(i);
                LocalDate want = fd.get(fd.size() - 1 - i);
                // 그날 자리가 없으면(같은 날 시험 여러 개 등) 그 앞날 가운데 가장 가까운 날
                for (int x = s.window.indexOf(want); x >= 0; x--) {
                    LocalDate d = s.window.get(x);
                    if (free.get(d) >= part) {
                        put(d, s.fin, part);
                        break;
                    }
                }
            }
            LocalDate eve = s.in.examDate().minusDays(1);
            LocalDate last = alloc.entrySet().stream().filter(e -> e.getValue().containsKey(s.fin))
                    .map(Map.Entry::getKey).max(Comparator.naturalOrder()).orElse(null);
            s.finalMoved = last != null && !last.equals(eve);
            if (s.finalMoved) {
                warnings.add(new Warning("EVE_MOVED", s.in.id(), last));
            }
        }

        /** R10: 내일 시험이면 오늘 총정리와 중요도 높은 항목의 복습만 제안한다. */
        void placeImminent(SubjectState s) {
            s.imminent = true;
            warnings.add(new Warning("IMMINENT", s.in.id(), null));
            boolean placed = false;
            if (s.fin != null && free.get(start) >= s.fin.total) {
                put(start, s.fin, s.fin.total);
                placed = true;
            }
            List<Unit> high = s.units.stream()
                    .filter(u -> u.kind == TaskKind.REVIEW && u.importance == Importance.HIGH && u.rem > 0)
                    .sorted(Comparator.comparingDouble(Unit::score).reversed().thenComparingInt(u -> u.order))
                    .toList();
            for (Unit u : high) {
                if (free.get(start) >= u.rem) {
                    put(start, u, u.rem);
                    placed = true;
                }
            }
            if (!placed && (s.fin != null || !high.isEmpty())) {
                // R10-2: 오늘 시간이 없어 우선 항목을 하나도 못 넣었으면, 날짜 없는 제안으로 남기고 알린다(빈 화면 대신)
                warnings.add(new Warning("IMMINENT_SHORT", s.in.id(), start));
                s.units.stream().filter(u -> !high.contains(u)).forEach(u -> u.rem = 0);
                return;
            }
            s.units.forEach(u -> u.rem = 0); // 나머지는 일정으로 만들지 않는다(부족분에도 넣지 않음)
            s.fin = null; // 넣지 못한 총정리도 부족분에 넣지 않는다
        }

        // R8-2·3: 구간 안에서 고르게. 하루에 넘치면 학습·복습 마지막 날이 빠른 과목부터 받고, 못 받은 분은 다음 날 몫에 더해진다
        void allocateDay(LocalDate d) {
            List<SubjectState> order = subjects.stream()
                    .filter(s -> !s.imminent && s.workEnd != null && !d.isAfter(s.workEnd) && s.remaining() > 0)
                    .sorted(Comparator.comparing((SubjectState s) -> s.workEnd)
                            .thenComparing(s -> -s.in.weight().ordinal())
                            .thenComparing(s -> s.rank))
                    .toList();
            int capLeft = free.get(d);
            for (SubjectState s : order) {
                if (capLeft <= 0) {
                    break;
                }
                int target = target(s, d);
                if (target > 0) {
                    capLeft = cut(s, d, Math.min(target, capLeft), capLeft);
                }
            }
            free.put(d, capLeft);
        }

        /** 그 과목이 오늘 할 분량 */
        int target(SubjectState s, LocalDate d) {
            int learn = s.remaining(TaskKind.LEARN);
            int review = s.remaining(TaskKind.REVIEW);
            if (s.shortMode) {
                return s.learnDays.contains(d) ? even(learn + review, s.learnSel, d) : 0;
            }
            if (s.slackDays.contains(d) || s.finalDays.contains(d)) {
                // 여유일은 밀린 분량만 받는다. 그래도 남으면 마지막 수단으로 총정리 날의 남는 시간(총정리 뒤)에 넣는다
                return learn + review;
            }
            if (s.learnDays.contains(d) && learn > 0) {
                return even(learn, s.learnSel, d);
            }
            if (s.reviewDays.contains(d)) {
                return learn + (review > 0 ? even(review, s.reviewSel, d) : 0); // 못 끝낸 학습이 먼저
            }
            return 0;
        }

        /** 남은 분량 ÷ 남은 선택일 수(10분 단위 올림). 선택일이 다 지났으면 남은 분량 전부. */
        int even(int rem, Set<LocalDate> sel, LocalDate d) {
            long left = sel.stream().filter(x -> !x.isBefore(d)).count();
            if (left == 0) {
                return rem;
            }
            if (!sel.contains(d)) {
                return 0;
            }
            return (int) (ceilDiv(rem, left * r.slot()) * r.slot());
        }

        /** 최소 단위: MIN_TASK. 단, 하루 가용이 그보다 작은 날은 그 가용(하루 30분 → 가용 20분이면 20분) */
        int minUnit(LocalDate d) {
            return Math.max(r.slot(), Math.min(r.minTask(), capacity.get(d)));
        }

        int minUnit(List<LocalDate> days) {
            return days.stream().mapToInt(this::minUnit).min().orElse(r.minTask());
        }

        /** 배정된 분량을 과목 순서대로 항목에 채운다. 남은 그날 시간을 돌려준다. */
        int cut(SubjectState s, LocalDate d, int budget, int capLeft) {
            int min = minUnit(d);
            for (Unit u : s.units) {
                if (budget <= 0) {
                    break;
                }
                if (u.rem == 0) {
                    continue;
                }
                int piece = Math.min(budget, u.rem);
                int after = u.rem - piece;
                if (after > 0 && after < min && u.rem <= capLeft) {
                    piece = u.rem; // 30분 미만 꼬리는 오늘 함께 끝낸다
                }
                boolean continuing = alloc.containsKey(d) && alloc.get(d).containsKey(u);
                if (piece < min && piece < u.rem && !continuing) {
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
            if (u.kind == TaskKind.FINAL || u.s.imminent || u.extraNo > 0) {
                free.put(d, free.get(d) - minutes);
            }
        }

        // R14: 여유 시간 활용. 기존 배치(R7·R8)가 다 끝난 뒤 남는 시간에만 추가 복습을 넣는다
        void placeExtraReviews() {
            List<SubjectState> normal = subjects.stream().filter(s -> !s.imminent).toList();
            if (normal.stream().anyMatch(s -> s.unplaced() > 0)) {
                return; // 부족하면 추가 복습 없음
            }
            // 여유 시간 = 시험 전날까지 쓸 수 있는 총 시간 − (학습 + 기본 복습 + 총정리 + 여유일 가용)
            Set<LocalDate> days = new java.util.HashSet<>();
            Set<LocalDate> slack = new java.util.HashSet<>();
            int need = 0;
            for (SubjectState s : normal) {
                days.addAll(s.window);
                slack.addAll(s.slackDays);
                need += s.units.stream().mapToInt(u -> u.initialRem).sum() + (s.fin != null ? s.fin.total : 0);
            }
            int total = days.stream().mapToInt(base::get).sum();
            need += slack.stream().mapToInt(base::get).sum();
            if (total <= 0 || total - need < r.extraSpareMinRatio() * total) {
                return; // 여유가 작으면 기존 동작 그대로
            }
            for (SubjectState s : normal) {
                if (s.shortMode || s.workEnd == null) {
                    continue;
                }
                Set<LocalDate> allowed = new java.util.HashSet<>(s.learnDays);
                allowed.addAll(s.reviewDays); // 여유일·총정리 구간에는 넣지 않는다
                LocalDate last = allowed.stream().max(Comparator.naturalOrder()).orElseThrow();
                // 중요도 높음·확실하지 않음 먼저, 그다음 범위 순서
                List<Unit> learns = s.units.stream().filter(u -> u.kind == TaskKind.LEARN)
                        .sorted(Comparator.comparingInt((Unit u) -> frequent(u) ? 0 : 1).thenComparingInt(u -> u.order))
                        .toList();
                for (Unit lu : learns) {
                    LocalDate anchor = learnedOn(s, lu);
                    if (anchor == null) {
                        continue; // 학습이 배치되지 않은 항목은 대상이 아니다
                    }
                    List<Integer> gaps = r.extraReviewIntervals();
                    int max = Math.min(gaps.size(), frequent(lu) ? r.extraReviewCountFrequent() : r.extraReviewCount());
                    int minutes = volumeOf(s, lu.itemId) == Volume.LARGE ? r.extraReviewLargeMin() : r.extraReviewMin();
                    // 이미 했거나 고정한 추가 복습은 회차에 센다
                    int already = (int) in.existing().stream()
                            .filter(t -> t.extra() && t.subjectId() == s.in.id() && java.util.Objects.equals(t.scopeItemId(), lu.itemId)
                                    && (t.done() || isKept(t)))
                            .count();
                    for (int i = already; i < max; i++) {
                        LocalDate want = anchor.plusDays(gaps.get(i));
                        if (want.isBefore(start)) {
                            continue; // 지난 회차는 다시 넣지 않는다(선택 항목이라 밀린 학습보다 앞서면 안 된다)
                        }
                        LocalDate until = i + 1 < gaps.size() ? anchor.plusDays(gaps.get(i + 1)) : last.plusDays(1);
                        for (LocalDate d = want; d.isBefore(until) && !d.isAfter(last); d = d.plusDays(1)) {
                            if (allowed.contains(d) && free.get(d) >= minutes) {
                                Unit x = new Unit(s, lu.itemId, lu.name, lu.importance, TaskKind.REVIEW, lu.order, minutes);
                                x.extraNo = i + 1;
                                x.extraOf = max;
                                x.extraGap = gaps.get(i);
                                put(d, x, minutes);
                                break;
                            }
                        }
                    }
                }
            }
        }

        boolean frequent(Unit u) {
            return u.importance == Importance.HIGH || u.importance == Importance.UNSURE;
        }

        Volume volumeOf(SubjectState s, Long itemId) {
            return s.in.items().stream().filter(i -> java.util.Objects.equals(i.id(), itemId)).map(ItemIn::volume)
                    .findFirst().orElse(Volume.NORMAL);
        }

        /** 그 항목의 학습을 마친 날: 이번 계산에서 배치한 마지막 날, 이미 다 했으면 마지막 완료 날. 다 못 넣었으면 null */
        LocalDate learnedOn(SubjectState s, Unit lu) {
            if (lu.rem > 0 || lu.total == 0) {
                return null;
            }
            LocalDate placed = alloc.entrySet().stream().filter(e -> e.getValue().containsKey(lu))
                    .map(Map.Entry::getKey).max(Comparator.naturalOrder()).orElse(null);
            if (placed != null) {
                return placed;
            }
            return in.existing().stream()
                    .filter(t -> !t.extra() && t.done() && t.kind() == TaskKind.LEARN && t.subjectId() == s.in.id()
                            && java.util.Objects.equals(t.scopeItemId(), lu.itemId) && t.date() != null)
                    .map(ExistingTask::date).max(Comparator.naturalOrder()).orElse(null);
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
                if (s.fin != null) {
                    left.add(s.fin);
                }
                for (Unit u : left) {
                    if (u.rem > 0) {
                        String title = u.baseTitle() + (count.containsKey(u) ? " (나머지)" : "");
                        tasks.add(new Task(null, s.in.id(), u.itemId, u.kind, title, u.rem, new Reason("UNPLACED",
                                s.imminent ? "내일 시험 · 오늘 시간이 모자라 못 넣은 우선 항목"
                                        : "시간이 모자라 아직 날짜를 정하지 못했어요")));
                    }
                }
            }
            return new Plan(start, tasks, days, shortage(), warnings);
        }

        /** 하루 안의 순서: 총정리 → 시험이 가까운 과목부터 → 과목 안에서는 R5 순서 */
        int dayGroup(Unit u) {
            return u.kind == TaskKind.FINAL ? 0 : u.extraNo > 0 ? 2 : 1; // 추가 복습은 그날 맨 뒤
        }

        Reason reason(Unit u, LocalDate d) {
            long dday = ChronoUnit.DAYS.between(d, u.s.in.examDate());
            if (u.s.imminent) {
                return new Reason("IMMINENT", u.kind == TaskKind.FINAL ? "내일 시험 · 총정리" : "내일 시험 · 중요도 높음");
            }
            if (u.extraNo > 0) {
                return new Reason("EXTRA_REVIEW", "D-" + dday + " · 추가 복습 · 학습 " + u.extraGap + "일 뒤");
            }
            if (u.kind == TaskKind.FINAL) {
                return u.s.finalMoved
                        ? new Reason("FINAL_MOVED", "D-" + dday + " · 전날 공부 시간이 없어 앞당김")
                        : new Reason("FINAL", "D-" + dday + " · 시험 전 총정리");
            }
            if (u.s.slackDays.contains(d) || (!u.s.shortMode && u.s.finalDays.contains(d))) {
                return new Reason("CATCH_UP", "D-" + dday + " · 여유일에 밀린 분량");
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
        return evenParts(minutes, (minutes + r.maxTask() - 1) / r.maxTask());
    }

    /** n개로 고르게(SLOT 단위, 앞 조각이 더 크다): 80, 2 → 40 + 40 */
    private List<Integer> evenParts(int minutes, int n) {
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
