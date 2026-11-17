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

    static int sum(Plan p, long subject, Long item, TaskKind kind) {
        return p.tasks().stream()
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

        assertThat(on(p, nov(18))).containsExactly("자료구조 3장 학습 80", "자료구조 3장 학습 70", "운영체제 1~2장 학습 50");
        assertThat(on(p, nov(19))).containsExactly("자료구조 3장 학습 80", "자료구조 3장 학습 70", "운영체제 1~2장 학습 50");
        assertThat(on(p, nov(20))).containsExactly("자료구조 4장 학습 80", "자료구조 4장 학습 70", "운영체제 3장 학습 40");
        assertThat(on(p, nov(21))).containsExactly("자료구조 4장 학습 50", "자료구조 5장 학습 70", "자료구조 5장 학습 60",
                "운영체제 3장 학습 60");
        assertThat(on(p, nov(22))).isEmpty();
        assertThat(on(p, nov(23))).containsExactly("자료구조 5장 학습 70", "자료구조 5장 학습 70", "운영체제 4장 학습 40");
        assertThat(on(p, nov(24))).containsExactly("자료구조 5장 학습 30", "자료구조 3장 복습 90", "운영체제 4장 학습 60");
        assertThat(on(p, nov(25))).containsExactly("자료구조 4장 복습 60", "자료구조 5장 복습 90", "운영체제 1~2장 복습 30");
        assertThat(on(p, nov(26))).containsExactly("자료구조 총정리 80", "운영체제 3장 복습 30");
        assertThat(on(p, nov(27))).containsExactly("운영체제 4장 복습 30");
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
                {18, 200, 200}, {19, 200, 200}, {20, 200, 190}, {21, 250, 240}, {22, 0, 0}, {23, 200, 180},
                {24, 200, 180}, {25, 200, 180}, {26, 200, 110}, {27, 100, 30}, {28, 250, 60}, {29, 0, 0}};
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
        assertThat(first.title()).isEqualTo("3장 학습 (1/4)"); // 300분 = 80 + 70 + 80 + 70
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

    // ---------- 예시 2: 같은 날 시험 두 개 (2차 배정) ----------

    @Test
    void 예시2_같은_날_시험은_2차_배정으로_모두_들어간다() {
        Plan p = plan(WED_10AM, week(240, 300, 0), List.of(ds(nov(27), dsItems()), os(nov(27))));

        assertThat(p.shortage()).isNull();
        assertThat(p.tasks()).allMatch(t -> t.date() != null);
        assertThat(on(p, nov(26))).containsExactly("자료구조 총정리 80", "운영체제 총정리 60");
        assertThat(sum(p, OS, 23L, TaskKind.REVIEW)).isEqualTo(30);
        // 두 과목 모두 학습 마감은 11/25
        assertThat(p.tasks()).filteredOn(t -> t.kind() != TaskKind.FINAL).allMatch(t -> !t.date().isAfter(nov(25)));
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
                new ExamShortage(DS, nov(27), 410, 410),
                new ExamShortage(OS, nov(30), 100, 510));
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
    void 오늘_시험인_과목은_일정을_만들지_않는다() {
        Plan p = plan(LocalDateTime.of(2026, 11, 27, 9, 0), week(240, 300, 0), List.of(ds(nov(27), dsItems())));
        assertThat(p.tasks()).isEmpty();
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
        assertThat(on(p, nov(20))).noneMatch(s -> s.startsWith("자료구조 4장"));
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
}
