package com.ddaypen.note;

import com.ddaypen.auth.AuthController.AuthUser;
import com.ddaypen.exchange.ManualExchange;
import com.ddaypen.note.NoteService.Confirmation;
import com.ddaypen.note.NoteService.Mode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 메모(F4) 작성·수정·삭제, 메모별 분석(F5)과 확인.
 * 분석 결과는 메모에 저장되지만 확인(POST /api/notes/{id}/confirm) 전에는 범위 항목·일정에 반영되지 않는다.
 */
@RestController
public class NoteController {

    record NoteRequest(@NotBlank(message = "메모 내용을 입력해 주세요.") @Size(max = 2000, message = "메모는 2000자까지 쓸 수 있어요.") String content) {

        @Override
        public String toString() {
            return "NoteRequest[***]"; // 원문이 로그에 찍히지 않게
        }
    }

    /** 붙여 넣은 AI 답. 원문이 로그에 찍히지 않게 toString을 가린다 */
    record ImportRequest(String text) {

        @Override
        public String toString() {
            return "ImportRequest[***]";
        }
    }

    record AnalyzeRequest(@NotNull(message = "분석 방식을 골라 주세요.") Mode mode) {
    }

    /** analysis: 분석 결과(분석 전이면 null). status가 ANALYZED면 아직 반영되지 않은 제안이다 */
    record NoteResponse(Long id, Long subjectId, String content, Instant createdAt, Instant updatedAt,
            ImportantNote.Status analysisStatus, Mode analysisMode, MemoAnalysis analysis, Instant analyzedAt,
            Instant confirmedAt) {
    }

    private final NoteService service;

    public NoteController(NoteService service) {
        this.service = service;
    }

    private NoteResponse view(ImportantNote n) {
        return new NoteResponse(n.getId(), n.getSubjectId(), n.getContent(), n.getCreatedAt(), n.getUpdatedAt(),
                n.getAnalysisStatus(), n.getAnalysisMode(), service.analysisOf(n).orElse(null), n.getAnalyzedAt(),
                n.getConfirmedAt());
    }

    @GetMapping("/api/subjects/{subjectId}/notes")
    public List<NoteResponse> list(@AuthenticationPrincipal AuthUser me, @PathVariable Long subjectId) {
        return service.list(me.id(), subjectId).stream().map(this::view).toList();
    }

    @PostMapping("/api/subjects/{subjectId}/notes")
    @ResponseStatus(HttpStatus.CREATED)
    public NoteResponse create(@AuthenticationPrincipal AuthUser me, @PathVariable Long subjectId,
            @Valid @RequestBody NoteRequest req) {
        return view(service.create(me.id(), subjectId, req.content()));
    }

    @PutMapping("/api/notes/{noteId}")
    public NoteResponse update(@AuthenticationPrincipal AuthUser me, @PathVariable Long noteId,
            @Valid @RequestBody NoteRequest req) {
        return view(service.update(me.id(), noteId, req.content()));
    }

    @DeleteMapping("/api/notes/{noteId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthUser me, @PathVariable Long noteId) {
        service.delete(me.id(), noteId);
    }

    /** mode=AI: 본인 키 → 서비스 기본 AI(한도·꺼짐이면 선택지 응답). mode=RULE: AI 없이 규칙으로(직접 입력의 제안값) */
    @PostMapping("/api/notes/{noteId}/analyze")
    public NoteResponse analyze(@AuthenticationPrincipal AuthUser me, @PathVariable Long noteId,
            @Valid @RequestBody AnalyzeRequest req) {
        return view(service.analyze(me.id(), noteId, req.mode()));
    }

    /** 내 AI에 물어보기 1단계: 요청 ID와 붙여 넣을 프롬프트(서비스 AI를 부르지 않는다) */
    @PostMapping("/api/notes/{noteId}/exchange")
    public ManualExchange.Issued exportPrompt(@AuthenticationPrincipal AuthUser me, @PathVariable Long noteId) {
        return service.exportPrompt(me.id(), noteId);
    }

    /** 내 AI에 물어보기 3단계: AI 앱의 답을 붙여 넣는다. 틀리면 problems(어디가 왜)로 알려 준다. 성공하면 확인 전 분석 결과 */
    @PostMapping("/api/notes/{noteId}/exchange/import")
    public NoteResponse importAnswer(@AuthenticationPrincipal AuthUser me, @PathVariable Long noteId,
            @RequestBody ImportRequest req) {
        return view(service.importAnswer(me.id(), noteId, req.text()));
    }

    /** 사용자가 확인·수정한 값으로 범위 항목을 바꾼다(새 항목은 AI 제안이면 출처 AI) */
    @PostMapping("/api/notes/{noteId}/confirm")
    public NoteResponse confirm(@AuthenticationPrincipal AuthUser me, @PathVariable Long noteId,
            @RequestBody Confirmation req) {
        return view(service.confirm(me.id(), noteId, req));
    }
}
