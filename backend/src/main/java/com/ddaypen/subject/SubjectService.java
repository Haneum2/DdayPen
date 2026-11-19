package com.ddaypen.subject;

import com.ddaypen.common.ApiException;
import com.ddaypen.user.UserRepository;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 과목·시험. 모든 메서드는 로그인한 사용자 id를 받아 본인 데이터만 다룬다. */
@Service
public class SubjectService {

    /** "오늘"의 기준. MVP는 국내 사용자 대상이라 한국 시간으로 고정한다. */
    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    /** 시험 날짜 상한: 올해부터 이만큼 뒤 해까지(프론트 components/datetime.js YEARS_AHEAD와 같다) */
    public static final int YEARS_AHEAD = 10;
    static final int COLOR_COUNT = 6;

    public record SubjectInput(String name, Integer color, ExamFormat examFormat, int difficulty, int studyAmount,
            ExamInput exam) {
    }

    /** scopeItems가 null이면 범위 항목은 그대로 둔다. */
    public record ExamInput(LocalDate date, LocalTime time, String scope, ExamWeight weight,
            List<ScopeItemInput> scopeItems) {
    }

    /** id가 있으면 수정, 없으면 추가. 목록 순서가 범위 순서다. */
    public record ScopeItemInput(Long id, String name, Importance importance, Volume volume, ScopeSource source) {
    }

    private final SubjectRepository subjects;
    private final UserRepository users;

    public SubjectService(SubjectRepository subjects, UserRepository users) {
        this.subjects = subjects;
        this.users = users;
    }

    /** 시험이 가까운 순, 시험이 없는 과목은 뒤로 */
    @Transactional(readOnly = true)
    public List<Subject> list(Long userId) {
        return subjects.findAllByUserId(userId).stream()
                .sorted(Comparator.comparing((Subject s) -> s.getExam() == null ? LocalDate.MAX : s.getExam().getDate())
                        .thenComparing(Subject::getName))
                .toList();
    }

    @Transactional(readOnly = true)
    public Subject get(Long userId, Long subjectId) {
        return find(userId, subjectId);
    }

    @Transactional
    public Subject create(Long userId, SubjectInput input) {
        checkNameFree(userId, input.name(), null);
        Subject subject = new Subject(users.getReferenceById(userId));
        int color = input.color() != null ? input.color() : nextColor(userId);
        subject.update(input.name().trim(), color, input.examFormat(), input.difficulty(), input.studyAmount());
        applyExam(subject, input.exam());
        return subjects.save(subject);
    }

    /** 전체 교체: exam이 null이면 시험 정보를 지운다. */
    @Transactional
    public Subject update(Long userId, Long subjectId, SubjectInput input) {
        Subject subject = find(userId, subjectId);
        checkNameFree(userId, input.name(), subjectId);
        int color = input.color() != null ? input.color() : subject.getColor();
        subject.update(input.name().trim(), color, input.examFormat(), input.difficulty(), input.studyAmount());
        applyExam(subject, input.exam());
        return subject;
    }

    @Transactional
    public Subject updateExam(Long userId, Long subjectId, ExamInput exam) {
        Subject subject = find(userId, subjectId);
        applyExam(subject, exam);
        return subject;
    }

    @Transactional
    public void delete(Long userId, Long subjectId) {
        subjects.delete(find(userId, subjectId));
    }

    private void applyExam(Subject subject, ExamInput input) {
        if (input == null) {
            subject.removeExam();
            return;
        }
        Exam exam = subject.getExam();
        // 날짜를 새로 정하거나 바꿀 때만 과거인지 검사한다(시험이 끝난 과목의 범위만 고치는 것은 허용).
        boolean dateChanged = exam == null || !exam.getDate().equals(input.date());
        if (dateChanged && input.date().isBefore(LocalDate.now(ZONE))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EXAM_DATE_PAST", "시험 날짜는 오늘이나 그 이후여야 해요.");
        }
        // 화면의 날짜 휠과 같은 범위(올해부터 YEARS_AHEAD년 뒤까지). 먼 날짜는 일정 계산이 날마다 돌아 서버를 오래 붙잡는다
        if (input.date().getYear() > LocalDate.now(ZONE).getYear() + YEARS_AHEAD) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EXAM_DATE_TOO_FAR",
                    "시험 날짜는 " + (LocalDate.now(ZONE).getYear() + YEARS_AHEAD) + "년까지 정할 수 있어요.");
        }
        String scope = input.scope() == null || input.scope().isBlank() ? null : input.scope().trim();
        Exam updated = subject.examForUpdate();
        updated.update(input.date(), input.time(), scope, input.weight());
        if (input.scopeItems() != null) {
            syncScopeItems(updated, input.scopeItems());
        }
    }

    /** 범위 항목 전체 교체: 추가·수정·삭제·순서 변경을 한 번에 한다. 시험이 없으면 400. */
    @Transactional
    public Subject replaceScopeItems(Long userId, Long subjectId, List<ScopeItemInput> items) {
        Subject subject = find(userId, subjectId);
        if (subject.getExam() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NO_EXAM", "시험 정보를 먼저 넣어 주세요.");
        }
        syncScopeItems(subject.getExam(), items);
        return subject;
    }

    private void syncScopeItems(Exam exam, List<ScopeItemInput> inputs) {
        Map<Long, ScopeItem> existing = new HashMap<>();
        exam.getScopeItems().forEach(i -> existing.put(i.getId(), i));
        List<ScopeItem> next = new ArrayList<>();
        for (int i = 0; i < inputs.size(); i++) {
            ScopeItemInput in = inputs.get(i);
            ScopeItem item = in.id() == null ? new ScopeItem(exam) : existing.remove(in.id());
            if (item == null) { // 이 시험의 항목이 아니다(다른 사람 것 포함)
                throw new ApiException(HttpStatus.BAD_REQUEST, "SCOPE_ITEM_NOT_FOUND", "범위 항목을 찾을 수 없어요.");
            }
            item.update(in.name().trim(), in.importance(), in.volume() == null ? Volume.NORMAL : in.volume(), i,
                    in.source() == null ? ScopeSource.MANUAL : in.source());
            next.add(item);
        }
        exam.getScopeItems().clear(); // 목록에서 빠진 항목은 orphanRemoval로 지워진다
        exam.getScopeItems().addAll(next);
    }

    /** 확인한 분석 결과를 반영할 때: 기존 항목 중요도 바꾸기 */
    public record ImportanceChange(Long scopeItemId, Importance importance, ScopeSource source) {
    }

    /** 확인한 분석 결과를 반영할 때: 새 항목(분량 보통, 범위 끝에 붙인다) */
    public record NewScopeItem(String name, Importance importance, ScopeSource source) {
    }

    /**
     * 사용자가 확인한 메모 분석 결과를 범위 항목에 반영한다. 이 시험의 항목이 아니면 400.
     * 같은 이름(띄어쓰기·대소문자 무시)의 항목이 이미 있으면 새로 만들지 않고 중요도만 바꾼다.
     */
    @Transactional
    public Subject applyConfirmedAnalysis(Long userId, Long subjectId, List<ImportanceChange> changes,
            List<NewScopeItem> additions) {
        Subject subject = find(userId, subjectId);
        Exam exam = subject.getExam();
        if (exam == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NO_EXAM", "시험 정보를 먼저 넣어 주세요.");
        }
        List<ScopeItem> items = exam.getScopeItems();
        for (ImportanceChange c : changes) {
            ScopeItem item = items.stream().filter(i -> i.getId().equals(c.scopeItemId())).findFirst()
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "SCOPE_ITEM_NOT_FOUND", "범위 항목을 찾을 수 없어요."));
            setImportance(item, c.importance(), c.source());
        }
        for (NewScopeItem n : additions) {
            String name = n.name().trim();
            java.util.Optional<ScopeItem> same = items.stream().filter(i -> flat(i.getName()).equals(flat(name))).findFirst();
            if (same.isPresent()) {
                setImportance(same.get(), n.importance(), n.source());
                continue;
            }
            if (items.size() >= 50) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "TOO_MANY_SCOPE_ITEMS", "범위 항목은 50개까지 넣을 수 있어요.");
            }
            ScopeItem created = new ScopeItem(exam);
            created.update(name, n.importance(), Volume.NORMAL, items.size(), n.source());
            items.add(created);
        }
        return subject;
    }

    private static void setImportance(ScopeItem item, Importance importance, ScopeSource source) {
        if (item.getImportance() != importance) {
            item.update(item.getName(), importance, item.getVolume(), item.getPosition(), source);
        }
    }

    private static String flat(String s) {
        return s.replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT);
    }

    private Subject find(Long userId, Long subjectId) {
        return subjects.findByIdAndUserId(subjectId, userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SUBJECT_NOT_FOUND", "과목을 찾을 수 없어요."));
    }

    private void checkNameFree(Long userId, String name, Long excludeId) {
        if (subjects.existsName(userId, name.trim(), excludeId)) {
            throw new ApiException(HttpStatus.CONFLICT, "SUBJECT_NAME_TAKEN", "같은 이름의 과목이 이미 있어요.");
        }
    }

    /** 아직 안 쓴 색 중 가장 앞 번호, 다 썼으면 순환 */
    private int nextColor(Long userId) {
        List<Integer> used = subjects.findColorsByUserId(userId);
        return IntStream.rangeClosed(1, COLOR_COUNT)
                .filter(c -> !used.contains(c))
                .findFirst()
                .orElse(used.size() % COLOR_COUNT + 1);
    }
}
