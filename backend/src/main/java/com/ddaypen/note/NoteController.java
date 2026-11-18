package com.ddaypen.note;

import com.ddaypen.auth.AuthController.AuthUser;
import com.ddaypen.note.NoteService.Analysis;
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
 * 메모 작성·수정·삭제와 분석. 분석은 저장하지 않고 결과만 돌려준다.
 * 사용자가 확인하면 프론트가 PUT /api/subjects/{id}/scope-items(출처 RULE 또는 AI)로 범위 항목에 반영한다.
 */
@RestController
public class NoteController {

    record NoteRequest(@NotBlank(message = "메모 내용을 입력해 주세요.") @Size(max = 2000, message = "메모는 2000자까지 쓸 수 있어요.") String content) {

        @Override
        public String toString() {
            return "NoteRequest[***]"; // 원문이 로그에 찍히지 않게
        }
    }

    record AnalyzeRequest(@NotNull(message = "분석 방식을 골라 주세요.") Mode mode) {
    }

    record NoteResponse(Long id, Long subjectId, String content, Instant createdAt, Instant updatedAt) {

        static NoteResponse of(ImportantNote n) {
            return new NoteResponse(n.getId(), n.getSubjectId(), n.getContent(), n.getCreatedAt(), n.getUpdatedAt());
        }
    }

    private final NoteService service;

    public NoteController(NoteService service) {
        this.service = service;
    }

    @GetMapping("/api/subjects/{subjectId}/notes")
    public List<NoteResponse> list(@AuthenticationPrincipal AuthUser me, @PathVariable Long subjectId) {
        return service.list(me.id(), subjectId).stream().map(NoteResponse::of).toList();
    }

    @PostMapping("/api/subjects/{subjectId}/notes")
    @ResponseStatus(HttpStatus.CREATED)
    public NoteResponse create(@AuthenticationPrincipal AuthUser me, @PathVariable Long subjectId,
            @Valid @RequestBody NoteRequest req) {
        return NoteResponse.of(service.create(me.id(), subjectId, req.content()));
    }

    @PutMapping("/api/notes/{noteId}")
    public NoteResponse update(@AuthenticationPrincipal AuthUser me, @PathVariable Long noteId,
            @Valid @RequestBody NoteRequest req) {
        return NoteResponse.of(service.update(me.id(), noteId, req.content()));
    }

    @DeleteMapping("/api/notes/{noteId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthUser me, @PathVariable Long noteId) {
        service.delete(me.id(), noteId);
    }

    /** mode=AI: 본인 키 → 서비스 기본 AI(한도·꺼짐이면 선택지 응답). mode=RULE: AI 없이 규칙으로 */
    @PostMapping("/api/subjects/{subjectId}/notes/analyze")
    public Analysis analyze(@AuthenticationPrincipal AuthUser me, @PathVariable Long subjectId,
            @Valid @RequestBody AnalyzeRequest req) {
        return service.analyze(me.id(), subjectId, req.mode());
    }
}
