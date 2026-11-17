package com.ddaypen.subject;

import com.ddaypen.auth.AuthController.AuthUser;
import com.ddaypen.subject.SubjectService.ExamInput;
import com.ddaypen.subject.SubjectService.ScopeItemInput;
import com.ddaypen.subject.SubjectService.SubjectInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/subjects")
public class SubjectController {

    record ScopeItemRequest(
            Long id,
            @NotBlank(message = "범위 항목 이름을 입력해 주세요.") @Size(max = 50, message = "범위 항목 이름은 50자까지 쓸 수 있어요.") String name,
            @NotNull(message = "중요도를 골라 주세요.") Importance importance,
            Volume volume,
            ScopeSource source) {

        ScopeItemInput toInput() {
            return new ScopeItemInput(id, name, importance, volume, source);
        }
    }

    static final int MAX_SCOPE_ITEMS = 50;

    static List<ScopeItemInput> toInputs(List<ScopeItemRequest> items) {
        return items == null ? null : items.stream().map(ScopeItemRequest::toInput).toList();
    }

    /** scopeItems를 빼고 보내면 범위 항목은 그대로 둔다. */
    record ExamRequest(
            @NotNull(message = "시험 날짜를 입력해 주세요.") LocalDate date,
            LocalTime time,
            @Size(max = 500, message = "시험 범위는 500자까지 쓸 수 있어요.") String scope,
            @NotNull(message = "비중을 골라 주세요.") ExamWeight weight,
            @Valid @Size(max = MAX_SCOPE_ITEMS, message = "범위 항목은 50개까지 넣을 수 있어요.") List<ScopeItemRequest> scopeItems) {

        ExamInput toInput() {
            return new ExamInput(date, time, scope, weight, toInputs(scopeItems));
        }
    }

    record ScopeItemsRequest(
            @NotNull @Valid @Size(max = MAX_SCOPE_ITEMS, message = "범위 항목은 50개까지 넣을 수 있어요.") List<ScopeItemRequest> items) {
    }

    record SubjectRequest(
            @NotBlank(message = "과목명을 입력해 주세요.") @Size(max = 30, message = "과목명은 30자까지 쓸 수 있어요.") String name,
            @Min(1) @Max(SubjectService.COLOR_COUNT) Integer color,
            @NotNull(message = "시험 형태를 골라 주세요.") ExamFormat examFormat,
            @NotNull @Min(value = 1, message = "난이도는 1~5 사이로 골라 주세요.") @Max(value = 5, message = "난이도는 1~5 사이로 골라 주세요.") Integer difficulty,
            @NotNull @Min(value = 1, message = "학습량은 1~5 사이로 골라 주세요.") @Max(value = 5, message = "학습량은 1~5 사이로 골라 주세요.") Integer studyAmount,
            @Valid ExamRequest exam) {

        SubjectInput toInput() {
            return new SubjectInput(name, color, examFormat, difficulty, studyAmount, exam == null ? null : exam.toInput());
        }
    }

    record ScopeItemResponse(Long id, String name, Importance importance, Volume volume, ScopeSource source) {

        static ScopeItemResponse of(ScopeItem i) {
            return new ScopeItemResponse(i.getId(), i.getName(), i.getImportance(), i.getVolume(), i.getSource());
        }
    }

    record ExamResponse(LocalDate date, LocalTime time, String scope, ExamWeight weight,
            List<ScopeItemResponse> scopeItems) {
    }

    record SubjectResponse(Long id, String name, int color, ExamFormat examFormat, int difficulty, int studyAmount,
            ExamResponse exam) {

        static SubjectResponse of(Subject s) {
            Exam e = s.getExam();
            return new SubjectResponse(s.getId(), s.getName(), s.getColor(), s.getExamFormat(), s.getDifficulty(),
                    s.getStudyAmount(),
                    e == null ? null : new ExamResponse(e.getDate(), e.getTime(), e.getScope(), e.getWeight(),
                            e.getScopeItems().stream().map(ScopeItemResponse::of).toList()));
        }
    }

    private final SubjectService service;

    public SubjectController(SubjectService service) {
        this.service = service;
    }

    @GetMapping
    public List<SubjectResponse> list(@AuthenticationPrincipal AuthUser me) {
        return service.list(me.id()).stream().map(SubjectResponse::of).toList();
    }

    @GetMapping("/{id}")
    public SubjectResponse get(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return SubjectResponse.of(service.get(me.id(), id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SubjectResponse create(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody SubjectRequest req) {
        return SubjectResponse.of(service.create(me.id(), req.toInput()));
    }

    @PutMapping("/{id}")
    public SubjectResponse update(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
            @Valid @RequestBody SubjectRequest req) {
        return SubjectResponse.of(service.update(me.id(), id, req.toInput()));
    }

    @PutMapping("/{id}/exam")
    public SubjectResponse updateExam(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
            @Valid @RequestBody ExamRequest req) {
        return SubjectResponse.of(service.updateExam(me.id(), id, req.toInput()));
    }

    /** 범위 항목 추가·수정·삭제·순서 변경을 한 번에: 보낸 목록이 곧 새 목록이다. AI 분석 확정(F5)도 이 API를 쓴다. */
    @PutMapping("/{id}/scope-items")
    public SubjectResponse replaceScopeItems(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
            @Valid @RequestBody ScopeItemsRequest req) {
        return SubjectResponse.of(service.replaceScopeItems(me.id(), id, toInputs(req.items())));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        service.delete(me.id(), id);
    }
}
