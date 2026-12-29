package com.queueless.queue.web;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.queueless.queue.application.QueueBoard;
import com.queueless.queue.application.QueueService;
import com.queueless.queue.application.QueueSnapshot;
import com.queueless.queue.domain.Queue;
import com.queueless.queue.domain.QueuePolicy;
import com.queueless.queue.domain.TokenStatus;
import com.queueless.scheduling.api.RankingPolicy;
import com.queueless.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class QueueController {

    private final QueueService queues;
    private final QueueBoard board;

    QueueController(QueueService queues, QueueBoard board) {
        this.queues = queues;
        this.board = board;
    }

    @Schema(requiredProperties = {"id", "branchId", "departmentId", "name", "code", "allowsRemoteJoin", "active",
        "version"})
    record QueueResponse(UUID id, UUID branchId, UUID departmentId, UUID doctorId, String name, String code,
                         boolean allowsRemoteJoin, boolean active, int version) {
        static QueueResponse of(Queue q) {
            return new QueueResponse(q.getId(), q.getBranchId(), q.getDepartmentId(), q.getDoctorId(), q.getName(),
                    q.getCode(), q.allowsRemoteJoin(), q.isActive(), q.getVersion());
        }
    }

    record CreateQueueRequest(
            @NotNull UUID departmentId, @Schema(description = "Empty for a queue any doctor serves") UUID doctorId,
            @NotBlank @Size(min = 2, max = 120) String name,
            @NotNull @Pattern(regexp = "[A-Z0-9]{1,4}", message = "Use 1 to 4 capital letters or digits.") String code,
            @NotNull Boolean allowsRemoteJoin) {
    }

    record UpdateQueueRequest(@NotBlank @Size(min = 2, max = 120) String name, @NotNull Boolean allowsRemoteJoin,
                              @NotNull Boolean active, @NotNull Integer version) {
    }

    @Schema(requiredProperties = {"appointmentBonus", "priorityBonus", "urgentBonus", "returningBonus", "maxBonus",
        "agingAfterMinutes", "agingFactor", "streakLimit", "streakWaitMinutes", "graceMinutes", "urgentAlertMinutes",
        "version"})
    record PolicyBody(
            @NotNull @Min(0) @Max(240) Integer appointmentBonus, @NotNull @Min(0) @Max(240) Integer priorityBonus,
            @NotNull @Min(0) @Max(240) Integer urgentBonus, @NotNull @Min(0) @Max(240) Integer returningBonus,
            @NotNull @Min(0) @Max(480) Integer maxBonus, @NotNull @Min(0) @Max(480) Integer agingAfterMinutes,
            @NotNull @DecimalMin("0.10") @DecimalMax("10") BigDecimal agingFactor,
            @NotNull @Min(1) @Max(20) Integer streakLimit, @NotNull @Min(0) @Max(240) Integer streakWaitMinutes,
            @NotNull @Min(0) @Max(120) Integer graceMinutes, @NotNull @Min(1) @Max(240) Integer urgentAlertMinutes,
            @NotNull Integer version) {
        static PolicyBody of(QueuePolicy p) {
            RankingPolicy r = p.ranking();
            return new PolicyBody(r.appointmentBonus(), r.priorityBonus(), r.urgentBonus(), r.returningBonus(),
                    r.maxBonus(), r.agingAfterMinutes(), BigDecimal.valueOf(r.agingFactor()), r.streakLimit(),
                    r.streakWaitMinutes(), p.getGraceMinutes(), p.getUrgentAlertMinutes(), p.getVersion());
        }

        RankingPolicy ranking() {
            return new RankingPolicy(appointmentBonus, priorityBonus, urgentBonus, returningBonus, maxBonus,
                    agingAfterMinutes, agingFactor.doubleValue(), streakLimit, streakWaitMinutes);
        }
    }

    record PauseRequest(@Size(max = 200) String reason) {
    }

    @Schema(requiredProperties = {"type", "status", "at"})
    record TokenHistoryResponse(String type, TokenStatus status, String actor, String reason, Instant at) {
    }

    @Schema(requiredProperties = {"doctorId", "served", "waiting", "missed"})
    record DoctorDayResponse(UUID doctorId, int served, int waiting, int missed, Integer averageMinutes, Double rating) {
    }

    @GetMapping("/queues")
    List<QueueResponse> list(@AuthenticationPrincipal CurrentUser user) {
        return queues.list(user).stream().map(QueueResponse::of).toList();
    }

    @PostMapping("/queues")
    @ResponseStatus(HttpStatus.CREATED)
    QueueResponse create(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody CreateQueueRequest b) {
        return QueueResponse.of(queues.create(user, b.departmentId(), b.doctorId(), b.name(), b.code(),
                b.allowsRemoteJoin()));
    }

    @PatchMapping("/queues/{id}")
    QueueResponse update(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                         @Valid @RequestBody UpdateQueueRequest b) {
        return QueueResponse.of(queues.update(user, id, b.name(), b.allowsRemoteJoin(), b.active(), b.version()));
    }

    @GetMapping("/queues/{id}/policy")
    PolicyBody policy(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return PolicyBody.of(queues.policy(user, id));
    }

    @PutMapping("/queues/{id}/policy")
    PolicyBody changePolicy(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                            @Valid @RequestBody PolicyBody b) {
        return PolicyBody.of(queues.changePolicy(user, id, b.ranking(), b.graceMinutes(), b.urgentAlertMinutes(),
                b.version()));
    }

    @GetMapping("/queues/live")
    List<QueueSnapshot> live(@AuthenticationPrincipal CurrentUser user, @RequestParam UUID branchId) {
        return board.ofBranch(user, branchId);
    }

    @GetMapping("/queues/{id}/live")
    QueueSnapshot liveQueue(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return board.one(user, id);
    }

    @PostMapping("/queues/{id}/pause")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void pause(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id, @Valid @RequestBody PauseRequest body) {
        queues.pause(user, id, body.reason());
    }

    @PostMapping("/queues/{id}/resume")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resume(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        queues.resume(user, id);
    }

    @PostMapping("/queues/{id}/close")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void close(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        queues.close(user, id);
    }

    @GetMapping("/tokens/{id}/history")
    List<TokenHistoryResponse> history(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return board.history(user, id).stream()
                .map(h -> new TokenHistoryResponse(h.type(), h.status(), h.actor(), h.reason(), h.at())).toList();
    }

    @GetMapping("/doctors/me/summary")
    DoctorDayResponse myDay(@AuthenticationPrincipal CurrentUser user) {
        QueueBoard.DoctorDay day = board.myDay(user);
        return new DoctorDayResponse(day.doctorId(), day.served(), day.waiting(), day.missed(), day.averageMinutes(), day.rating());
    }
}
