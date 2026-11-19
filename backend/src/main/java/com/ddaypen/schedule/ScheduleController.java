package com.ddaypen.schedule;

import com.ddaypen.auth.AuthController.AuthUser;
import com.ddaypen.schedule.ScheduleEngine.TaskKey;
import com.ddaypen.schedule.ScheduleService.Preview;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ScheduleController {

    /** exclude: 빼기 후보 가운데 사용자가 뺀 항목 */
    record PreviewRequest(Set<TaskKey> exclude) {
    }

    record AcceptRequest(Set<TaskKey> exclude, @NotBlank String previewHash) {
    }

    record TaskUpdateRequest(Boolean done, Boolean locked) {
    }

    record TaskResponse(Long id, Long subjectId, Long scopeItemId, LocalDate date, TaskKind kind, String title,
            int minutes, String reasonCode, String reasonText, String detail, boolean done, boolean locked) {

        static TaskResponse of(StudyTask t) {
            return new TaskResponse(t.getId(), t.getSubjectId(), t.getScopeItemId(), t.getDate(), t.getKind(),
                    t.getTitle(), t.getMinutes(), t.getReasonCode(), t.getReasonText(), t.getDetail(), t.isDone(),
                    t.isLocked());
        }
    }

    private final ScheduleService service;

    public ScheduleController(ScheduleService service) {
        this.service = service;
    }

    /** 저장하지 않고 계산 결과만 돌려준다. 부족하면 shortage에 부족분과 빼기 후보가 온다. */
    @PostMapping("/api/schedule/preview")
    public Preview preview(@AuthenticationPrincipal AuthUser me, @RequestBody(required = false) PreviewRequest req) {
        return service.preview(me.id(), req == null ? null : req.exclude());
    }

    /** 마지막으로 수락한 일정 이후 바뀐 것(재조정 안내). 저장하지 않는다 */
    @GetMapping("/api/schedule/status")
    public ScheduleService.Status status(@AuthenticationPrincipal AuthUser me) {
        return service.status(me.id());
    }

    @PostMapping("/api/schedule/accept")
    public List<TaskResponse> accept(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody AcceptRequest req) {
        return service.accept(me.id(), req.exclude(), req.previewHash()).stream().map(TaskResponse::of).toList();
    }

    @GetMapping("/api/tasks")
    public List<TaskResponse> tasks(@AuthenticationPrincipal AuthUser me) {
        return service.list(me.id()).stream().map(TaskResponse::of).toList();
    }

    @PatchMapping("/api/tasks/{id}")
    public TaskResponse update(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
            @RequestBody TaskUpdateRequest req) {
        return TaskResponse.of(service.update(me.id(), id, req.done(), req.locked()));
    }
}
