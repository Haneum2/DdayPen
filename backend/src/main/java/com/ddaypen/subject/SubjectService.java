package com.ddaypen.subject;

import com.ddaypen.common.ApiException;
import com.ddaypen.user.UserRepository;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 과목·시험. 모든 메서드는 로그인한 사용자 id를 받아 본인 데이터만 다룬다. */
@Service
public class SubjectService {

    /** "오늘"의 기준. MVP는 국내 사용자 대상이라 한국 시간으로 고정한다. */
    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    static final int COLOR_COUNT = 6;

    public record SubjectInput(String name, Integer color, ExamFormat examFormat, int difficulty, int confidence,
            ExamInput exam) {
    }

    public record ExamInput(LocalDate date, LocalTime time, String scope, ExamWeight weight) {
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
        subject.update(input.name().trim(), color, input.examFormat(), input.difficulty(), input.confidence());
        applyExam(subject, input.exam());
        return subjects.save(subject);
    }

    /** 전체 교체: exam이 null이면 시험 정보를 지운다. */
    @Transactional
    public Subject update(Long userId, Long subjectId, SubjectInput input) {
        Subject subject = find(userId, subjectId);
        checkNameFree(userId, input.name(), subjectId);
        int color = input.color() != null ? input.color() : subject.getColor();
        subject.update(input.name().trim(), color, input.examFormat(), input.difficulty(), input.confidence());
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
        String scope = input.scope() == null || input.scope().isBlank() ? null : input.scope().trim();
        subject.examForUpdate().update(input.date(), input.time(), scope, input.weight());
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
