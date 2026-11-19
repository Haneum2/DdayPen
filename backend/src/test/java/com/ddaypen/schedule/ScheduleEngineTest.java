package com.ddaypen.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import com.ddaypen.schedule.ScheduleEngine.Candidate;
import com.ddaypen.schedule.ScheduleEngine.Day;
import com.ddaypen.schedule.ScheduleEngine.ExamShortage;
import com.ddaypen.schedule.ScheduleEngine.ExistingTask;
import com.ddaypen.schedule.ScheduleEngine.Input;
import com.ddaypen.schedule.ScheduleEngine.ItemIn;
import com.ddaypen.schedule.ScheduleEngine.Plan;
import com.ddaypen.schedule.ScheduleEngine.SubjectIn;
import com.ddaypen.schedule.ScheduleEngine.Task;
import com.ddaypen.schedule.ScheduleEngine.TaskKey;
import com.ddaypen.schedule.ScheduleEngine.Warning;
import com.ddaypen.subject.ExamWeight;
import com.ddaypen.subject.Importance;
import com.ddaypen.subject.Volume;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** docs/schedule-rules.md의 수치 예시를 그대로 옮긴 테스트. 문서 예시가 바뀌면 여기도 바꾼다. */
class ScheduleEngineTest {

    final ScheduleEngine engine = new ScheduleEngine(ScheduleRules.defaults());

    // ---------- 4장 공통 조건 ----------

    static final LocalDateTime WED_10AM = LocalDateTime.of(2026, 11, 18, 10, 0);
    static final long DS = 1; // 자료구조
    static final long OS = 2; // 운영체제

    static Map<DayOfWeek, Integer> week(int weekday, int sat, int sun) {
        Map<DayOfWeek, Integer> m = new EnumMap<>(DayOfWeek.class);
        for (DayOfWeek d : DayOfWeek.values()) {
            m.put(d, weekday);
        }
        m.put(DayOfWeek.SATURDAY, sat);
        m.put(DayOfWeek.SUNDAY, sun);
        return m;
    }

    static ItemIn item(long id, String name, Importance importance) {
        return new ItemIn(id, name, importance, Volume.NORMAL);
    }

    static List<ItemIn> dsItems() {
        return new ArrayList<>(List.of(item(13, "3장", Importance.HIGH), item(14, "4장", Importance.NORMAL),
                item(15, "5장", Importance.HIGH)));
    }

    static SubjectIn ds(LocalDate exam, List<ItemIn> items) {
        return new SubjectIn(DS, "자료구조", 4, 2, exam, LocalTime.of(10, 0), ExamWeight.HIGH, items);
    }

    static SubjectIn os(LocalDate exam) {
        return new SubjectIn(OS, "운영체제", 3, 4, exam, LocalTime.of(13, 0), ExamWeight.NORMAL,
                List.of(item(21, "1~2장", Importance.NORMAL), item(22, "3장", Importance.NORMAL),
                        item(23, "4장", Importance.UNSURE)));
    }

    static LocalDate nov(int day) {
        return LocalDate.of(2026, 11, day);
    }

    Plan plan(LocalDateTime now, Map<DayOfWeek, Integer> week, List<SubjectIn> subjects) {
        return plan(now, week, subjects, List.of(), Set.of());
    }

    Plan plan(LocalDateTime now, Map<DayOfWeek, Integer> week, List<SubjectIn> subjects, List<ExistingTask> existing,
            Set<TaskKey> exclude) {
        return engine.plan(new Input(now, week, subjects, existing, exclude));
    }

    Plan example1() {
        return plan(WED_10AM, week(240, 300, 0), List.of(ds(nov(27), dsItems()), os(nov(30))));
    }

    /** "자료구조 3장 학습 80" 꼴. 제목의 (1/4) 번호는 뺀다. */
    static List<String> on(Plan p, LocalDate date) {
        return p.tasks().stream().filter(t -> date.equals(t.date())).map(ScheduleEngineTest::label).toList();
    }

    static String label(Task t) {
        String subject = t.subjectId() == DS ? "자료구조" : "운영체제";
        return subject + " " + t.title().replaceAll(" \\(.*\\)$", "") + " " + t.minutes();
    }

    /** R14 추가 복습인지. 기본 배치 규칙을 검사할 때는 뺀다. */
    static boolean isExtra(Task t) {
        return t.reason().code().equals("EXTRA_REVIEW");
    }

    /** 기본 배치(추가 복습 제외) 분 합계 */
    static int sum(Plan p, long subject, Long item, TaskKind kind) {
        return p.tasks().stream()
                .filter(t -> !isExtra(t))
                .filter(t -> t.subjectId() == subject && java.util.Objects.equals(t.scopeItemId(), item) && t.kind() == kind)
                .mapToInt(Task::minutes).sum();
    }

    static Day day(Plan p, LocalDate date) {
        return p.days().stream().filter(d -> d.date().equals(date)).findFirst().orElseThrow();
    }

    // ---------- 예시 1: 이어서 보는 시험 두 개 (부족 없음) ----------

    @Test
    void 예시1_날짜별_배정표가_문서와_같다() {
        Plan p = example1();

        // 자료구조: 가용일 8일 → 학습 5(18~23) · 복습 2(24·25) · 여유 0 · 총정리 1(26)
        // 운영체제: 가용일 10일 → 학습 5(18~23) · 복습 3(24~26) · 여유 1(27) · 총정리 1(28, 일요일 29는 0분)
        assertThat(on(p, nov(18))).containsExactly("자료구조 3장 학습 80", "자료구조 3장 학습 80", "운영체제 1~2장 학습 40");
        assertThat(on(p, nov(19))).containsExactly("자료구조 3장 학습 70", "자료구조 3장 학습 70", "운영체제 1~2장 학습 60");
        assertThat(on(p, nov(20))).containsExactly("자료구조 4장 학습 90", "자료구조 4장 학습 80", "운영체제 3장 학습 30");
        assertThat(on(p, nov(21))).containsExactly("자료구조 4장 학습 30", "자료구조 5장 학습 70", "자료구조 5장 학습 70",
                "운영체제 3장 학습 70");
        assertThat(on(p, nov(22))).isEmpty();
        assertThat(on(p, nov(23))).containsExactly("자료구조 5장 학습 80", "자료구조 5장 학습 80", "운영체제 4장 학습 40");
        assertThat(on(p, nov(24))).containsExactly("자료구조 3장 복습 90", "자료구조 4장 복습 30", "운영체제 4장 학습 60");
        assertThat(on(p, nov(25))).containsExactly("자료구조 4장 복습 30", "자료구조 5장 복습 90", "운영체제 1~2장 복습 30",
                "운영체제 3장 복습 30");
        assertThat(on(p, nov(26))).containsExactly("자료구조 총정리 80", "운영체제 4장 복습 30");
        assertThat(on(p, nov(27))).isEmpty(); // 운영체제 여유일
        assertThat(on(p, nov(28))).containsExactly("운영체제 총정리 60");
        assertThat(on(p, nov(29))).isEmpty();
        assertThat(on(p, nov(30))).isEmpty();

        assertThat(p.shortage()).isNull();
        assertThat(p.tasks()).allMatch(t -> t.date() != null);
    }

    @Test
    void 예시1_날짜별_가용과_배정_합계() {
        Plan p = example1();
        int[][] expected = { // 날짜, 가용, 배정
                {18, 200, 200}, {19, 200, 200}, {20, 200, 200}, {21, 250, 240}, {22, 0, 0}, {23, 200, 200},
                {24, 200, 180}, {25, 200, 180}, {26, 200, 110}, {27, 100, 0}, {28, 250, 60}, {29, 0, 0}};
        for (int[] e : expected) {
            Day d = day(p, nov(e[0]));
            assertThat(new int[] {d.capacity(), d.planned()}).as("11/%d", e[0]).containsExactly(e[1], e[2]);
        }
    }

    @Test
    void 예시1_필요_시간_R4_R5_R6() {
        Plan p = example1();
        // 자료구조 계수 1.2 × 1.15 × 1.2 = 1.656: 3장(높음) 300, 4장 200, 5장(높음) 300
        assertThat(sum(p, DS, 13L, TaskKind.LEARN)).isEqualTo(300);
        assertThat(sum(p, DS, 14L, TaskKind.LEARN)).isEqualTo(200);
        assertThat(sum(p, DS, 15L, TaskKind.LEARN)).isEqualTo(300);
        assertThat(sum(p, DS, 13L, TaskKind.REVIEW)).isEqualTo(90);
        assertThat(sum(p, DS, 14L, TaskKind.REVIEW)).isEqualTo(60);
        assertThat(sum(p, DS, null, TaskKind.FINAL)).isEqualTo(80);
        // 운영체제 계수 0.85: 각 장 100, 복습 30, 총정리 30 → 최소값 60
        assertThat(sum(p, OS, 23L, TaskKind.LEARN)).isEqualTo(100);
        assertThat(sum(p, OS, 23L, TaskKind.REVIEW)).isEqualTo(30);
        assertThat(sum(p, OS, null, TaskKind.FINAL)).isEqualTo(60);
    }

    @Test
    void 예시1_제목과_이유_기본_문구() {
        Plan p = example1();
        Task first = p.tasks().get(0);
        assertThat(first.title()).isEqualTo("3장 학습 (1/4)"); // 300분 = 80 + 80 + 70 + 70
        assertThat(first.reason().code()).isEqualTo("PACE");
        assertThat(first.reason().text()).isEqualTo("D-9 · 중요도 높음 · 학습량 적음");

        Task osFinal = p.tasks().stream().filter(t -> t.subjectId() == OS && t.kind() == TaskKind.FINAL).findFirst().orElseThrow();
        assertThat(osFinal.title()).isEqualTo("총정리");
        assertThat(osFinal.reason().code()).isEqualTo("FINAL_MOVED");
        assertThat(osFinal.reason().text()).isEqualTo("D-2 · 전날 공부 시간이 없어 앞당김");
    }

    @Test
    void R7_3_전날_가용이_0이면_총정리를_앞날로_옮기고_경고() {
        Plan p = example1();
        assertThat(p.warnings()).anyMatch(w -> w.code().equals("EVE_MOVED") && w.subjectId() == OS && w.date().equals(nov(28)));
    }

    @Test
    void R7_4_시험_당일은_다른_과목이_가용의_절반만_쓴다() {
        assertThat(day(example1(), nov(27)).capacity()).isEqualTo(100);
    }

    // ---------- 예시 2: 같은 날 시험 두 개 (총정리 날 남는 시간을 마지막 수단으로) ----------

    @Test
    void 예시2_같은_날_시험은_자투리를_총정리_날에_넣어_모두_들어간다() {
        Plan p = plan(WED_10AM, week(240, 300, 0), List.of(ds(nov(27), dsItems()), os(nov(27))));

        assertThat(p.shortage()).isNull();
        assertThat(p.tasks()).allMatch(t -> t.date() != null);
        // 필요 1430분 / 가용 1450분: 24·25일에 20분씩 남지만 30분 미만이라 못 쓰고, 총정리 날 남는 시간에 들어간다
        assertThat(on(p, nov(26))).containsExactly("자료구조 총정리 80", "운영체제 총정리 60", "운영체제 4장 복습 30");
        Task catchUp = p.tasks().stream().filter(t -> nov(26).equals(t.date()) && t.kind() == TaskKind.REVIEW).findFirst().orElseThrow();
        assertThat(catchUp.reason().code()).isEqualTo("CATCH_UP");
    }

    // ---------- 예시 3: 부족 (빼기 후보) ----------

    static List<SubjectIn> example3Subjects() {
        List<ItemIn> items = dsItems();
        items.add(item(16, "6장", Importance.NORMAL));
        items.add(item(17, "7장", Importance.NORMAL));
        return List.of(ds(nov(27), items), os(nov(30)));
    }

    @Test
    void 예시3_시험별_부족분() {
        Plan p = plan(WED_10AM, week(180, 300, 0), example3Subjects());

        assertThat(day(p, nov(18)).capacity()).isEqualTo(150);
        assertThat(day(p, nov(27)).capacity()).isEqualTo(70);
        assertThat(sum(p, DS, null, TaskKind.FINAL)).isEqualTo(120);
        assertThat(p.shortage().byExam()).containsExactly(
                new ExamShortage(DS, nov(27), 380, 380), // 7장 학습 30분이 총정리 날 남는 시간에 들어간다
                new ExamShortage(OS, nov(30), 130, 510));
        assertThat(p.shortage().totalMinutes()).isEqualTo(510);
        // 못 넣은 항목은 지우지 않고 날짜 없이 남는다
        assertThat(p.tasks().stream().filter(t -> t.date() == null).mapToInt(Task::minutes).sum()).isEqualTo(510);
    }

    @Test
    void 예시3_빼기_후보는_점수_낮은_순_같으면_뒤_항목부터() {
        Plan p = plan(WED_10AM, week(180, 300, 0), example3Subjects());

        assertThat(p.shortage().candidates()).containsExactly(
                new Candidate(DS, 17L, TaskKind.REVIEW, "7장 복습", 60, 0.83),
                new Candidate(DS, 16L, TaskKind.REVIEW, "6장 복습", 60, 0.83),
                new Candidate(DS, 14L, TaskKind.REVIEW, "4장 복습", 60, 0.83),
                new Candidate(DS, 15L, TaskKind.REVIEW, "5장 복습", 90, 1.24),
                new Candidate(DS, 13L, TaskKind.REVIEW, "3장 복습", 90, 1.24),
                new Candidate(DS, 17L, TaskKind.LEARN, "7장 학습", 200, 1.38));
        assertThat(p.shortage().candidates().stream().mapToInt(Candidate::minutes).sum()).isEqualTo(560);
    }

    @Test
    void 예시3_후보를_모두_빼고_다시_계산하면_부족이_없다() {
        Plan first = plan(WED_10AM, week(180, 300, 0), example3Subjects());
        Set<TaskKey> exclude = first.shortage().candidates().stream()
                .map(c -> new TaskKey(c.subjectId(), c.scopeItemId(), c.kind()))
                .collect(Collectors.toSet());

        Plan p = plan(WED_10AM, week(180, 300, 0), example3Subjects(), List.of(), exclude);

        assertThat(p.shortage()).isNull();
        assertThat(sum(p, DS, null, TaskKind.FINAL)).isEqualTo(100); // 학습 1000분의 10%
        assertThat(sum(p, DS, 17L, TaskKind.LEARN)).isZero();
    }

    // ---------- R1·R2 ----------

    @Test
    void R1_가용_시간은_여유_15퍼센트를_빼고_10분_단위로_내린다() {
        Plan p = example1();
        assertThat(day(p, nov(19)).capacity()).isEqualTo(200); // 240 × 0.85 = 204
        assertThat(day(p, nov(21)).capacity()).isEqualTo(250); // 300 × 0.85 = 255
        assertThat(day(p, nov(22)).capacity()).isZero();
    }

    @Test
    void R2_22시_이후에_만들면_내일부터() {
        Plan p = plan(LocalDateTime.of(2026, 11, 18, 22, 10), week(240, 300, 0), List.of(ds(nov(27), dsItems())));
        assertThat(p.start()).isEqualTo(nov(19));
        assertThat(p.tasks()).noneMatch(t -> nov(18).equals(t.date()));
    }

    @Test
    void R2_오늘_가용은_22시까지_남은_시간을_넘지_않는다() {
        List<SubjectIn> subjects = List.of(ds(nov(27), dsItems()));
        assertThat(day(plan(LocalDateTime.of(2026, 11, 18, 21, 30), week(240, 300, 0), subjects), nov(18)).capacity())
                .isEqualTo(30);
        assertThat(day(plan(LocalDateTime.of(2026, 11, 18, 21, 0), week(240, 300, 0), subjects), nov(18)).capacity())
                .isEqualTo(60);
        assertThat(day(plan(LocalDateTime.of(2026, 11, 18, 14, 0), week(240, 300, 0), subjects), nov(18)).capacity())
                .isEqualTo(200);
    }

    // ---------- R4 분량 ----------

    @Test
    void R4_분량_많음은_두_배() {
        List<ItemIn> items = List.of(new ItemIn(14L, "4장", Importance.NORMAL, Volume.LARGE));
        Plan p = plan(WED_10AM, week(240, 300, 0), List.of(ds(nov(27), items)));
        assertThat(sum(p, DS, 14L, TaskKind.LEARN)).isEqualTo(400); // 120 × 2.0 × 1.656 = 397.4
    }

    @Test
    void 범위_항목이_없으면_범위_전체_480분_기준으로_계산하고_안내() {
        Plan p = plan(WED_10AM, week(240, 300, 0), List.of(ds(nov(27), List.of())));
        assertThat(sum(p, DS, null, TaskKind.LEARN)).isEqualTo(790); // 480 × 1.656 = 794.9
        assertThat(p.tasks()).filteredOn(t -> t.kind() == TaskKind.LEARN)
                .allMatch(t -> t.title().startsWith("시험 범위 전체 학습"))
                .allMatch(t -> t.reason().text().contains("범위 전체"));
        assertThat(p.warnings()).anyMatch(w -> w.code().equals("NO_SCOPE_ITEMS") && w.subjectId() == DS);
    }

    // ---------- R3·R9 ----------

    @Test
    void 모든_날이_0분이면_필요_시간_전부가_부족분() {
        Plan p = plan(WED_10AM, week(0, 0, 0), List.of(ds(nov(27), dsItems())));
        assertThat(p.tasks()).allMatch(t -> t.date() == null);
        assertThat(p.shortage().totalMinutes()).isEqualTo(800 + 240 + 80);
    }

    // ---------- R10 임박 ----------

    @Test
    void R10_내일_시험이면_총정리와_중요도_높은_복습만_제안() {
        Plan p = plan(LocalDateTime.of(2026, 11, 26, 10, 0), week(240, 300, 0), List.of(ds(nov(27), dsItems())));

        assertThat(on(p, nov(26))).containsExactly("자료구조 총정리 80", "자료구조 3장 복습 90");
        assertThat(day(p, nov(26)).free()).isEqualTo(30); // 5장 복습 90분은 안 들어가 여유로 둔다
        assertThat(p.shortage()).isNull();
        assertThat(p.tasks()).allMatch(t -> t.reason().code().equals("IMMINENT"));
        assertThat(p.warnings()).anyMatch(w -> w.code().equals("IMMINENT"));
    }

    @Test
    void 오늘_시험인_과목은_일정을_만들지_않고_R10_3_경고를_붙인다() {
        Plan p = plan(LocalDateTime.of(2026, 11, 27, 9, 0), week(240, 300, 0), List.of(ds(nov(27), dsItems())));
        assertThat(p.tasks()).isEmpty();
        assertThat(p.warnings()).containsExactly(new Warning("EXAM_TOO_SOON", DS, nov(27)));
    }

    @Test
    void R10_3_22시_이후에_내일_시험_일정을_만들면_조용히_건너뛰지_않고_알린다() {
        Plan p = plan(LocalDateTime.of(2026, 11, 26, 23, 0), week(240, 300, 0), List.of(ds(nov(27), dsItems())));
        assertThat(p.tasks()).isEmpty();
        assertThat(p.warnings()).containsExactly(new Warning("EXAM_TOO_SOON", DS, nov(27)));
    }

    @Test
    void 지난_시험은_경고_없이_뺀다() {
        Plan p = plan(LocalDateTime.of(2026, 11, 28, 9, 0), week(240, 300, 0), List.of(ds(nov(27), dsItems())));
        assertThat(p.tasks()).isEmpty();
        assertThat(p.warnings()).isEmpty();
    }

    @Test
    void R10_2_내일_시험인데_오늘_시간이_0이면_우선_항목을_날짜_없는_제안으로_남긴다() {
        Plan p = plan(LocalDateTime.of(2026, 11, 26, 10, 0), week(0, 0, 0), List.of(ds(nov(27), dsItems())));

        assertThat(p.tasks()).isNotEmpty().allMatch(t -> t.date() == null);
        assertThat(p.tasks()).extracting(Task::kind).containsOnly(TaskKind.FINAL, TaskKind.REVIEW);
        assertThat(p.tasks()).extracting(Task::scopeItemId).doesNotContain(14L); // 보통 중요도(4장)는 제안하지 않는다
        assertThat(p.tasks()).allMatch(t -> t.reason().text().startsWith("내일 시험 · 오늘 시간이 모자라"));
        assertThat(p.warnings()).extracting(Warning::code).contains("IMMINENT", "IMMINENT_SHORT");
        assertThat(p.shortage()).isNull(); // 임박 과목은 부족분·빼기 후보 대상이 아니다
    }

    // ---------- R11 고정 ----------

    @Test
    void R11_고정_항목은_그날_가용과_항목_분량에서_먼저_뺀다() {
        ExistingTask locked = new ExistingTask(DS, 13L, TaskKind.LEARN, nov(21), 80, false, true);
        Plan p = plan(WED_10AM, week(240, 300, 0), List.of(ds(nov(27), dsItems()), os(nov(30))), List.of(locked), Set.of());

        assertThat(sum(p, DS, 13L, TaskKind.LEARN)).isEqualTo(220); // 300 − 80
        int newOnSat = p.tasks().stream().filter(t -> nov(21).equals(t.date())).mapToInt(Task::minutes).sum();
        assertThat(newOnSat).isLessThanOrEqualTo(170); // 250 − 80
        assertThat(day(p, nov(21)).planned()).isEqualTo(80 + newOnSat);
        assertThat(p.shortage()).isNull();
    }

    @Test
    void R11_고정_항목만으로_가용을_넘으면_경고하고_그날은_비운다() {
        ExistingTask locked = new ExistingTask(DS, 13L, TaskKind.LEARN, nov(19), 240, false, true);
        Plan p = plan(WED_10AM, week(240, 300, 0), List.of(ds(nov(27), dsItems())), List.of(locked), Set.of());
        assertThat(p.warnings()).anyMatch(w -> w.code().equals("LOCKED_OVER_CAPACITY") && w.date().equals(nov(19)));
        assertThat(on(p, nov(19))).isEmpty();
    }

    // ---------- R12 완료·놓친 항목 ----------

    @Test
    void R12_놓친_항목은_남은_날에_다시_나뉜다() {
        List<ExistingTask> existing = List.of(
                new ExistingTask(DS, 13L, TaskKind.LEARN, nov(18), 150, true, false),
                new ExistingTask(OS, 21L, TaskKind.LEARN, nov(18), 50, true, false),
                new ExistingTask(DS, 13L, TaskKind.LEARN, nov(19), 150, false, false), // 못 함
                new ExistingTask(OS, 21L, TaskKind.LEARN, nov(19), 50, false, false));
        Plan p = plan(LocalDateTime.of(2026, 11, 20, 10, 0), week(240, 300, 0),
                List.of(ds(nov(27), dsItems()), os(nov(30))), existing, Set.of());

        // 몫은 남은 890분 × 200 / 1050 = 169.5 → 170분(원래 150분). 놓친 3장 150분이 맨 앞으로 돌아와 먼저 채워지고,
        // 남는 20분은 30분 미만이라 4장을 새로 시작하지 않는다(R8-3).
        assertThat(on(p, nov(20))).startsWith("자료구조 3장 학습 80", "자료구조 3장 학습 70");
        assertThat(sum(p, DS, 13L, TaskKind.LEARN)).isEqualTo(150); // 완료한 150분만 빠졌다
        assertThat(p.tasks()).noneMatch(t -> t.date() != null && t.date().isBefore(nov(20)));
    }

    @Test
    void 이미_한_총정리는_다시_넣지_않는다() {
        ExistingTask done = new ExistingTask(DS, null, TaskKind.FINAL, nov(18), 80, true, false);
        Plan p = plan(WED_10AM, week(240, 300, 0), List.of(ds(nov(27), dsItems())), List.of(done), Set.of());
        assertThat(sum(p, DS, null, TaskKind.FINAL)).isZero();
    }

    @Test
    void 같은_입력이면_같은_결과() {
        assertThat(example1()).isEqualTo(example1());
        Set<LocalDate> dates = new HashSet<>();
        example1().days().forEach(d -> assertThat(dates.add(d.date())).isTrue());
    }

    // ---------- R8 구간 나누기: 남은 기간별 ----------

    static List<LocalDate> datesOf(Plan p, long subject, TaskKind kind) {
        return p.tasks().stream().filter(t -> !isExtra(t) && t.subjectId() == subject && t.kind() == kind && t.date() != null)
                .map(Task::date).distinct().sorted().toList();
    }

    static int minutesOn(Plan p, long subject, LocalDate date) {
        return p.tasks().stream().filter(t -> !isExtra(t) && t.subjectId() == subject && date.equals(t.date()))
                .mapToInt(Task::minutes).sum();
    }

    static void noDayOverCapacity(Plan p) {
        assertThat(p.days()).allMatch(d -> d.planned() <= d.capacity());
    }

    @Test
    void R8_12일_남음_학습_복습_여유_총정리_구간으로_고르게() {
        // 11/30 시험, 가용일 10일(일요일 제외) → 학습 5 · 복습 3 · 여유 1 · 총정리 1
        Plan p = plan(WED_10AM, week(240, 300, 0), List.of(ds(nov(30), dsItems())));

        assertThat(datesOf(p, DS, TaskKind.LEARN)).containsExactly(nov(18), nov(19), nov(20), nov(21), nov(23));
        assertThat(datesOf(p, DS, TaskKind.REVIEW)).containsExactly(nov(24), nov(25), nov(26));
        assertThat(on(p, nov(27))).isEmpty(); // 여유일은 비워 둔다
        assertThat(on(p, nov(28))).containsExactly("자료구조 총정리 80"); // 29일(일) 0분이라 28일
        // 학습 800분 ÷ 5일 = 160분 안팎, 복습 240분 ÷ 3일 = 80분 안팎(항목 경계 때문에 ±30분)
        for (LocalDate d : datesOf(p, DS, TaskKind.LEARN)) {
            assertThat(minutesOn(p, DS, d)).as("%s", d).isBetween(140, 170);
        }
        for (LocalDate d : datesOf(p, DS, TaskKind.REVIEW)) {
            assertThat(minutesOn(p, DS, d)).as("%s", d).isBetween(60, 90);
        }
        noDayOverCapacity(p);
        assertThat(p.shortage()).isNull();
    }

    @Test
    void R8_30일_남음_뒤쪽까지_퍼지고_하루_30분_미만으로_쪼개지_않는다() {
        // 12/18 시험, 가용일 26일 → 학습 14 · 복습 7 · 여유 2 · 총정리 3
        Plan p = plan(WED_10AM, week(240, 300, 0), List.of(os(nov(18).plusDays(30))));
        LocalDate dec = LocalDate.of(2026, 12, 1);

        List<LocalDate> learn = datesOf(p, OS, TaskKind.LEARN);
        // 300분 ÷ 30분 = 10일을 골라 14일 구간에 띄워 놓는다(30분 미만 꼬리를 합치면서 하루 덜 쓸 수 있다)
        assertThat(learn.size()).isBetween(9, 10);
        assertThat(learn.get(learn.size() - 1)).isEqualTo(dec); // 학습 구간 끝까지 퍼진다(앞쪽 몰림 없음)
        assertThat(datesOf(p, OS, TaskKind.REVIEW)).containsExactly(dec.plusDays(4), dec.plusDays(7), dec.plusDays(9));
        assertThat(on(p, dec.plusDays(11))).isEmpty(); // 여유일 12/12(토)·12/14(월)
        assertThat(on(p, dec.plusDays(13))).isEmpty();
        assertThat(on(p, dec.plusDays(14))).isEmpty(); // 총정리 구간 12/15~17 중 60분은 두 조각이라 12/15는 비어 있다
        assertThat(on(p, dec.plusDays(15))).containsExactly("운영체제 총정리 30"); // 60분 → 30 + 30
        assertThat(on(p, dec.plusDays(16))).containsExactly("운영체제 총정리 30");
        assertThat(p.tasks()).filteredOn(t -> t.date() != null && !isExtra(t))
                .allMatch(t -> minutesOn(p, OS, t.date()) >= 30); // 최소 단위
        noDayOverCapacity(p);
    }

    @Test
    void R8_5_3일_남음_구간을_나누지_않고_학습부터_채우며_모자라면_부족분() {
        // 11/21 시험, 가용일 3일(18·19·20) → 학습·복습 한 구간, 총정리는 20일, 여유일 없음
        Plan p = plan(WED_10AM, week(240, 300, 0), List.of(ds(nov(21), dsItems())));

        assertThat(on(p, nov(18))).containsExactly("자료구조 3장 학습 100", "자료구조 3장 학습 100");
        assertThat(on(p, nov(20)).get(0)).isEqualTo("자료구조 총정리 80");
        assertThat(day(p, nov(20)).planned()).isLessThanOrEqualTo(200);
        // 필요 1120분(학습·복습 1040 + 총정리 80), 가용 600분. 20일은 총정리 뒤 120분 중 4장 학습 100분만 들어가
        // 학습·복습은 500분만 배치 → 부족 540분
        assertThat(p.shortage().totalMinutes()).isEqualTo(540);
        assertThat(p.shortage().candidates().get(0).kind()).isEqualTo(TaskKind.REVIEW);
    }

    @Test
    void R8_5_분량이_적으면_3일이어도_고르게() {
        List<ItemIn> one = List.of(new ItemIn(14L, "4장", Importance.NORMAL, Volume.SMALL)); // 학습 100, 복습 30
        Plan p = plan(WED_10AM, week(240, 300, 0), List.of(ds(nov(21), one)));
        assertThat(minutesOn(p, DS, nov(18))).isEqualTo(50);
        assertThat(minutesOn(p, DS, nov(19))).isEqualTo(50);
        assertThat(on(p, nov(20))).containsExactly("자료구조 총정리 60", "자료구조 4장 복습 30");
    }

    @Test
    void 과목_여러_개_부족한_과목이_여유_있는_과목을_앞으로_끌어오지_않는다() {
        // 실제로 있었던 일: 자료구조 시험이 이틀 뒤라 부족한데, 운영체제(11/30)까지 앞 이틀에 몰렸다
        Plan p = plan(WED_10AM, week(600, 300, 0), List.of(ds(nov(20), dsItems()), os(nov(30))));

        assertThat(p.shortage().byExam().get(0)).isEqualTo(new ExamShortage(DS, nov(20), 110, 110));
        assertThat(p.shortage().byExam().get(1).minutes()).isZero();
        assertThat(datesOf(p, OS, TaskKind.LEARN)).containsExactly(nov(20), nov(21), nov(23));
        assertThat(datesOf(p, OS, TaskKind.REVIEW)).containsExactly(nov(24), nov(25), nov(26));
        assertThat(on(p, nov(27))).isEmpty();
        assertThat(on(p, nov(28))).containsExactly("운영체제 총정리 60");
        noDayOverCapacity(p);
    }

    @Test
    void 과목_여러_개_하루에_넘치면_시험이_빠른_과목이_먼저_받고_뒤_과목은_다음_날로_밀린다() {
        Plan p = example1();
        // 11/18: 자료구조 몫 160분을 먼저 받고 운영체제는 몫 60분 중 남은 40분만 받는다
        assertThat(minutesOn(p, DS, nov(18))).isEqualTo(160);
        assertThat(minutesOn(p, OS, nov(18))).isEqualTo(40);
        // 밀린 20분은 다음 날 몫(260 ÷ 4 = 65 → 70분)에 더해진다
        assertThat(minutesOn(p, OS, nov(19))).isEqualTo(60);
        assertThat(sum(p, OS, 21L, TaskKind.LEARN)).isEqualTo(100);
    }

    @Test
    void 여유일은_밀린_분량이_있을_때만_쓴다() {
        // 평일 3시간: 운영체제(12일)의 학습·복습이 구간 안에 다 안 들어가면 여유일(27일)이 받는다
        Plan roomy = plan(WED_10AM, week(240, 300, 0), List.of(ds(nov(30), dsItems())));
        assertThat(on(roomy, nov(27))).isEmpty();

        Plan tight = plan(WED_10AM, week(120, 120, 0), List.of(ds(nov(30), dsItems())));
        assertThat(minutesOn(tight, DS, nov(27))).isPositive();
        assertThat(tight.tasks()).filteredOn(t -> nov(27).equals(t.date()))
                .allMatch(t -> t.reason().code().equals("CATCH_UP"));
    }

    // ---------- 재조정(5단계)과의 관계: 같은 엔진을 오늘 기준으로 다시 돌린다 ----------

    @Test
    void 재조정_복습_구간인데_학습이_남았으면_학습부터_넣고_구간은_오늘_기준으로_다시_나눈다() {
        // 3장·4장 학습만 끝낸 채 11/24에 다시 만든다(시험 11/30): 가용일 24·25·26·27·28 → 학습 3 · 복습 1 · 총정리 1
        List<ExistingTask> done = List.of(
                new ExistingTask(DS, 13L, TaskKind.LEARN, nov(18), 300, true, false),
                new ExistingTask(DS, 14L, TaskKind.LEARN, nov(20), 200, true, false));
        Plan p = plan(LocalDateTime.of(2026, 11, 24, 9, 0), week(240, 300, 0), List.of(ds(nov(30), dsItems())), done, Set.of());

        assertThat(datesOf(p, DS, TaskKind.LEARN)).containsExactly(nov(24), nov(25), nov(26)); // 5장 300분 ÷ 3일
        assertThat(sum(p, DS, 15L, TaskKind.LEARN)).isEqualTo(300);
        assertThat(sum(p, DS, 13L, TaskKind.LEARN)).isZero(); // 완료한 것은 다시 넣지 않는다
        assertThat(datesOf(p, DS, TaskKind.REVIEW)).allMatch(d -> !d.isBefore(nov(26)));
        assertThat(on(p, nov(28))).contains("자료구조 총정리 80");
        noDayOverCapacity(p);
    }

    @Test
    void 재조정_학습을_다_했으면_학습_구간_날도_복습이_쓴다() {
        List<ExistingTask> done = List.of(
                new ExistingTask(DS, 13L, TaskKind.LEARN, nov(18), 300, true, false),
                new ExistingTask(DS, 14L, TaskKind.LEARN, nov(18), 200, true, false),
                new ExistingTask(DS, 15L, TaskKind.LEARN, nov(19), 300, true, false));
        Plan p = plan(LocalDateTime.of(2026, 11, 20, 9, 0), week(240, 300, 0), List.of(ds(nov(30), dsItems())), done, Set.of());

        // 복습 240분이 11/20부터 고르게(학습 구간을 비워 두지 않는다)
        assertThat(datesOf(p, DS, TaskKind.REVIEW).get(0)).isEqualTo(nov(20));
        assertThat(datesOf(p, DS, TaskKind.LEARN)).isEmpty();
    }

    @Test
    void 재조정_다른_구간에_고정한_항목은_그대로_두고_그만큼_뺀다() {
        // 학습 구간 날(11/19)에 3장 복습 90분을 고정
        ExistingTask locked = new ExistingTask(DS, 13L, TaskKind.REVIEW, nov(19), 90, false, true);
        Plan p = plan(WED_10AM, week(240, 300, 0), List.of(ds(nov(30), dsItems())), List.of(locked), Set.of());

        assertThat(sum(p, DS, 13L, TaskKind.REVIEW)).isZero(); // 고정한 90분이 3장 복습 전부
        assertThat(day(p, nov(19)).planned()).isLessThanOrEqualTo(200);
        assertThat(day(p, nov(19)).planned() - minutesOn(p, DS, nov(19))).isEqualTo(90);
        assertThat(p.shortage()).isNull();
    }

    // ---------- R14 여유 시간 활용 (추가 복습) ----------

    static final List<Integer> GAPS = List.of(1, 3, 7, 14);

    static List<Task> extras(Plan p, long subject, Long item) {
        return p.tasks().stream().filter(t -> isExtra(t) && t.subjectId() == subject
                && java.util.Objects.equals(t.scopeItemId(), item)).sorted(java.util.Comparator.comparing(Task::date)).toList();
    }

    static LocalDate learnEnd(Plan p, long subject, Long item) {
        return p.tasks().stream().filter(t -> !isExtra(t) && t.subjectId() == subject && t.kind() == TaskKind.LEARN
                && java.util.Objects.equals(t.scopeItemId(), item) && t.date() != null)
                .map(Task::date).max(LocalDate::compareTo).orElseThrow();
    }

    /** 회차 i(0부터)는 학습을 마친 날 + 간격[i] 이후, 다음 간격 전에 놓인다 */
    static void spacedAfterLearning(Plan p, long subject, Long item) {
        LocalDate anchor = learnEnd(p, subject, item);
        List<Task> xs = extras(p, subject, item);
        for (int i = 0; i < xs.size(); i++) {
            LocalDate d = xs.get(i).date();
            assertThat(d).as("%d회차", i + 1).isAfterOrEqualTo(anchor.plusDays(GAPS.get(i)));
            if (i + 1 < GAPS.size()) {
                assertThat(d).as("%d회차", i + 1).isBefore(anchor.plusDays(GAPS.get(i + 1)));
            }
            assertThat(xs.get(i).kind()).isEqualTo(TaskKind.REVIEW);
            assertThat(xs.get(i).title()).contains("추가 복습 (" + (i + 1) + "/");
        }
    }

    static final LocalDate DAY60 = nov(18).plusDays(60);

    @Test
    void R14_60일_하루_30분이면_여유가_없어_추가_복습이_없다() {
        Plan p = plan(WED_10AM, week(30, 30, 30), List.of(ds(DAY60, dsItems())));

        // 하루 가용 20분(30 × 0.85 → 10분 단위 내림): 최소 단위가 그날 가용으로 낮아져 일정이 만들어진다
        assertThat(day(p, nov(18)).capacity()).isEqualTo(20);
        assertThat(p.shortage()).isNull();
        assertThat(p.tasks()).noneMatch(ScheduleEngineTest::isExtra);
        noDayOverCapacity(p);
    }

    @Test
    void R14_60일_하루_2시간이면_추가_복습이_간격대로_들어가고_항목당_상한을_넘지_않는다() {
        Plan p = plan(WED_10AM, week(120, 120, 120), List.of(ds(DAY60, dsItems())));

        assertThat(extras(p, DS, 13L)).hasSize(4); // 3장 높음: 1·3·7·14일
        assertThat(extras(p, DS, 14L)).hasSize(3); // 4장 보통: 1·3·7일
        assertThat(extras(p, DS, 15L)).hasSize(4);
        for (Long item : List.of(13L, 14L, 15L)) {
            spacedAfterLearning(p, DS, item);
        }
        assertThat(extras(p, DS, 13L)).extracting(Task::title)
                .containsExactly("3장 추가 복습 (1/4)", "3장 추가 복습 (2/4)", "3장 추가 복습 (3/4)", "3장 추가 복습 (4/4)");
        assertThat(extras(p, DS, 13L).get(2).reason().text()).endsWith("추가 복습 · 학습 7일 뒤");
        assertThat(extras(p, DS, 13L)).allMatch(t -> t.minutes() == 30);
        // 기본 배치는 그대로: 학습·기본 복습·총정리 분량이 같다
        assertThat(sum(p, DS, 13L, TaskKind.LEARN)).isEqualTo(300);
        assertThat(sum(p, DS, 13L, TaskKind.REVIEW)).isEqualTo(90);
        noDayOverCapacity(p);
        assertThat(p.shortage()).isNull();
    }

    @Test
    void R14_6_40일_이상이면_학습을_앞쪽에서_끝낸다() {
        // 가용일 60일 → 학습 구간 21일(35%)이라 학습은 12/8까지, 그 뒤는 복습
        Plan p = plan(WED_10AM, week(120, 120, 120), List.of(ds(DAY60, dsItems())));
        assertThat(datesOf(p, DS, TaskKind.LEARN).get(datesOf(p, DS, TaskKind.LEARN).size() - 1)).isEqualTo(LocalDate.of(2026, 12, 8));
        assertThat(datesOf(p, DS, TaskKind.REVIEW)).allMatch(d -> d.isAfter(LocalDate.of(2026, 12, 8)));

        // 30일이면 기존 비율(학습 약 55%) 그대로
        Plan p30 = plan(WED_10AM, week(240, 300, 0), List.of(ds(nov(18).plusDays(30), dsItems())));
        List<LocalDate> learn30 = datesOf(p30, DS, TaskKind.LEARN);
        assertThat(learn30.get(learn30.size() - 1)).isAfter(LocalDate.of(2026, 11, 30));
    }

    @Test
    void R14_여유일과_총정리_구간은_추가_복습으로_채우지_않고_남는_날은_비워_둔다() {
        Plan p = plan(WED_10AM, week(120, 120, 120), List.of(ds(DAY60, dsItems())));
        LocalDate lastExtra = p.tasks().stream().filter(ScheduleEngineTest::isExtra).map(Task::date).max(LocalDate::compareTo).orElseThrow();
        // 시험 전 열흘(여유일·총정리 구간)에는 추가 복습이 없다
        assertThat(lastExtra).isBefore(DAY60.minusDays(10));
        // 상한까지 채운 뒤 남는 날은 비어 있다(쉬는 날)
        assertThat(p.days().stream().filter(d -> d.capacity() > 0 && d.planned() == 0).count()).isGreaterThan(10);
    }

    @Test
    void R14_분량_많음은_추가_복습을_조금_길게() {
        List<ItemIn> items = List.of(new ItemIn(13L, "3장", Importance.NORMAL, Volume.LARGE),
                new ItemIn(14L, "4장", Importance.NORMAL, Volume.NORMAL));
        Plan p = plan(WED_10AM, week(120, 120, 120), List.of(ds(DAY60, items)));
        assertThat(extras(p, DS, 13L)).isNotEmpty().allMatch(t -> t.minutes() == 40);
        assertThat(extras(p, DS, 14L)).isNotEmpty().allMatch(t -> t.minutes() == 30);
    }

    @Test
    void R14_중요도_높음과_확실하지_않음은_보통보다_추가_복습이_많다() {
        List<ItemIn> items = List.of(item(13L, "3장", Importance.HIGH), item(14L, "4장", Importance.NORMAL),
                item(15L, "5장", Importance.UNSURE));
        Plan p = plan(WED_10AM, week(120, 120, 120), List.of(ds(DAY60, items)));
        assertThat(extras(p, DS, 13L).size()).isGreaterThan(extras(p, DS, 14L).size());
        assertThat(extras(p, DS, 15L).size()).isGreaterThan(extras(p, DS, 14L).size());
    }

    @Test
    void R14_30일_과목_여러_개도_과목마다_추가_복습이_들어가고_하루_상한을_넘지_않는다() {
        Plan p = plan(WED_10AM, week(240, 300, 0), List.of(ds(nov(18).plusDays(30), dsItems()), os(nov(18).plusDays(28))));

        for (Long item : List.of(13L, 14L, 15L)) {
            assertThat(extras(p, DS, item)).isNotEmpty();
            spacedAfterLearning(p, DS, item);
        }
        for (Long item : List.of(21L, 22L, 23L)) {
            assertThat(extras(p, OS, item)).isNotEmpty();
            spacedAfterLearning(p, OS, item);
        }
        noDayOverCapacity(p);
        assertThat(p.shortage()).isNull();
    }

    @Test
    void R14_3일처럼_짧으면_추가_복습이_없다() {
        Plan p = plan(WED_10AM, week(600, 600, 600), List.of(ds(nov(21), List.of(item(13L, "3장", Importance.HIGH)))));
        assertThat(p.shortage()).isNull(); // 시간이 넉넉해도
        assertThat(p.tasks()).noneMatch(ScheduleEngineTest::isExtra);
    }

    @Test
    void R14_여유가_작은_문서_예시에는_추가_복습이_없다() {
        assertThat(example1().tasks()).noneMatch(ScheduleEngineTest::isExtra);
    }

    // ---------- 재조정 우선순위: 추가 복습이 먼저 줄어든다 ----------

    @Test
    void 재조정_일정이_밀려_여유가_줄면_학습은_그대로_두고_추가_복습부터_없어진다() {
        LocalDate exam = LocalDate.of(2026, 12, 18);
        Map<DayOfWeek, Integer> week = week(180, 180, 0);
        Plan before = plan(WED_10AM, week, List.of(ds(exam, dsItems())));
        assertThat(before.tasks()).anyMatch(ScheduleEngineTest::isExtra);

        // 아무것도 못 한 채 12/7에 다시 만든다: 가용 10일 1500분 중 필요 1120 + 여유일 150 → 여유 15%
        Plan after = plan(LocalDateTime.of(2026, 12, 7, 9, 0), week, List.of(ds(exam, dsItems())), List.of(), Set.of());
        assertThat(after.tasks()).noneMatch(ScheduleEngineTest::isExtra);
        assertThat(after.shortage()).isNull();
        assertThat(sum(after, DS, 13L, TaskKind.LEARN) + sum(after, DS, 14L, TaskKind.LEARN) + sum(after, DS, 15L, TaskKind.LEARN))
                .isEqualTo(800);
    }

    @Test
    void 재조정_완료하거나_고정한_추가_복습은_남고_회차에_센다() {
        // 3장 학습 완료(11/10), 1회차 추가 복습 완료(11/11), 2회차는 11/19에 고정
        List<ExistingTask> existing = List.of(
                new ExistingTask(DS, 13L, TaskKind.LEARN, nov(10), 300, true, false),
                new ExistingTask(DS, 13L, TaskKind.REVIEW, nov(11), 30, true, false, true),
                new ExistingTask(DS, 13L, TaskKind.REVIEW, nov(19), 30, false, true, true));
        Plan p = plan(WED_10AM, week(120, 120, 120), List.of(ds(DAY60, dsItems())), existing, Set.of());

        // 기본 복습 90분은 그대로(추가 복습 분을 기본 복습에서 빼지 않는다)
        assertThat(sum(p, DS, 13L, TaskKind.REVIEW)).isEqualTo(90);
        // 4회 중 2회는 이미 있으므로 새로 만드는 것은 많아야 2회(3·4회차)
        assertThat(extras(p, DS, 13L)).hasSizeLessThanOrEqualTo(2)
                .allMatch(t -> t.title().startsWith("3장 추가 복습 (3/4)") || t.title().startsWith("3장 추가 복습 (4/4)"));
        // 고정한 날의 가용에서 30분을 먼저 뺀다
        assertThat(day(p, nov(19)).planned()).isGreaterThanOrEqualTo(30);
    }

    @Test
    void 재조정_지난_날_못_한_추가_복습은_다시_넣지_않는다() {
        // 3장 학습은 11/10에 끝냈다 → 1·3·7일 뒤(11/11·13·17)는 이미 지났고 14일 뒤(11/24)만 남는다
        List<ExistingTask> existing = List.of(new ExistingTask(DS, 13L, TaskKind.LEARN, nov(10), 300, true, false));
        Plan p = plan(WED_10AM, week(120, 120, 120), List.of(ds(DAY60, dsItems())), existing, Set.of());

        assertThat(extras(p, DS, 13L)).extracting(Task::title).containsExactly("3장 추가 복습 (4/4)");
        assertThat(extras(p, DS, 13L).get(0).date()).isAfterOrEqualTo(nov(24));
    }
}
