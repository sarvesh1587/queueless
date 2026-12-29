package com.queueless.queue.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.queueless.queue.domain.QueueDay;
import com.queueless.queue.domain.QueueToken;
import com.queueless.queue.domain.TokenAction;
import com.queueless.queue.domain.TokenStatus;
import com.queueless.scheduling.api.Urgency;
import com.queueless.scheduling.api.WaitRange;
import io.swagger.v3.oas.annotations.media.Schema;

/** One queue right now, as staff see it. {@code revision} goes up with every change. */
@Schema(requiredProperties = {"queueId", "name", "code", "branchId", "departmentId", "departmentName", "serviceDate",
    "status", "revision", "calculatedAt", "canPause", "canClose", "canCall", "waiting", "served", "missed", "tokens"})
public record QueueSnapshot(
        UUID queueId, String name, String code, UUID branchId, UUID departmentId, String departmentName, UUID doctorId,
        String doctorName, LocalDate serviceDate, QueueDay.Status status, String pausedReason, long revision,
        @Schema(description = "Estimates are as of this moment") Instant calculatedAt,
        boolean canPause, boolean canClose, boolean canCall, int waiting, int served, int missed,
        @Schema(description = "Called and in the room first, then waiting in calling order, then held and skipped")
        List<Entry> tokens) {

    @Schema(name = "QueueEntry", requiredProperties = {"id", "code", "status", "lane", "urgency", "returning", "patientId", "patientName",
        "patientNumber", "queuedAt", "waitingSince", "actions"})
    public record Entry(
            UUID id, String code, TokenStatus status, QueueToken.Lane lane, Urgency urgency, boolean returning,
            UUID patientId, String patientName, String patientNumber, String visitType, Instant queuedAt,
            Instant waitingSince, Instant calledAt, Instant startedAt, UUID doctorId, String doctorName, String room,
            @Schema(description = "Place in line, starting at 1; only while waiting") Integer position,
            @Schema(description = "Empty while nobody can tell, for example when no doctor is working") WaitRange estimatedWait,
            List<TokenAction> actions) {
    }
}
