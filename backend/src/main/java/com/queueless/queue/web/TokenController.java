package com.queueless.queue.web;

import java.util.List;
import java.util.UUID;

import com.queueless.queue.application.TokenService;
import com.queueless.queue.application.TokenService.Issued;
import com.queueless.queue.domain.TokenStatus;
import com.queueless.scheduling.api.Urgency;
import com.queueless.shared.persistence.Idempotency;
import com.queueless.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class TokenController {

    private static final String KEY = "Idempotency-Key";

    private final TokenService tokens;
    private final Idempotency idempotency;

    TokenController(TokenService tokens, Idempotency idempotency) {
        this.tokens = tokens;
        this.idempotency = idempotency;
    }

    @Schema(requiredProperties = {"id", "queueId", "code", "status"})
    record TokenResponse(UUID id, UUID queueId, String code, TokenStatus status) {
        static TokenResponse of(Issued token) {
            return new TokenResponse(token.id(), token.queueId(), token.code(), token.status());
        }
    }

    record WalkInRequest(@NotNull UUID patientId, UUID consultationTypeId,
                         @Schema(description = "Anything but ROUTINE needs the permission to record urgency")
                         Urgency urgency) {
    }

    record CallRequest(@Schema(description = "Needed only when reception calls for a shared queue") UUID doctorId,
                       @Schema(description = "Leave out to use the room the doctor sits in") UUID counterId,
                       @Size(max = 200) String reason) {
    }

    record ReasonRequest(@Size(max = 200) String reason) {
    }

    record UrgencyRequest(@NotNull Urgency urgency, @Size(max = 200) String reason) {
    }

    record ReassignRequest(@NotNull UUID queueId, @Size(max = 200) String reason) {
    }

    @PostMapping("/queues/{id}/tokens")
    @ResponseStatus(HttpStatus.CREATED)
    TokenResponse walkIn(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                         @RequestHeader(KEY) String key, @Valid @RequestBody WalkInRequest b) {
        return idempotency.once(user, key, List.of("walk-in", id, b), TokenResponse.class, () -> TokenResponse.of(
                tokens.walkIn(user, id, b.patientId(), b.consultationTypeId(), b.urgency())));
    }

    @PostMapping("/queues/{id}/call-next")
    TokenResponse callNext(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                           @RequestHeader(KEY) String key, @Valid @RequestBody CallRequest b) {
        return idempotency.once(user, key, List.of("call-next", id, b), TokenResponse.class,
                () -> TokenResponse.of(tokens.callNext(user, id, b.doctorId(), b.counterId())));
    }

    @PostMapping("/tokens/{id}/call")
    TokenResponse call(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                       @Valid @RequestBody CallRequest b) {
        return TokenResponse.of(tokens.call(user, id, b.doctorId(), b.counterId(), b.reason()));
    }

    @PostMapping("/tokens/{id}/recall")
    TokenResponse recall(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return TokenResponse.of(tokens.recall(user, id));
    }

    @PostMapping("/tokens/{id}/skip")
    TokenResponse skip(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return TokenResponse.of(tokens.skip(user, id));
    }

    @PostMapping("/tokens/{id}/hold")
    TokenResponse hold(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                       @Valid @RequestBody ReasonRequest b) {
        return TokenResponse.of(tokens.hold(user, id, b.reason()));
    }

    @PostMapping("/tokens/{id}/release")
    TokenResponse release(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return TokenResponse.of(tokens.release(user, id));
    }

    @PostMapping("/tokens/{id}/cancel")
    TokenResponse cancel(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                         @Valid @RequestBody ReasonRequest b) {
        return TokenResponse.of(tokens.cancel(user, id, b.reason()));
    }

    @PostMapping("/tokens/{id}/no-show")
    TokenResponse noShow(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return TokenResponse.of(tokens.noShow(user, id));
    }

    @PostMapping("/tokens/{id}/start")
    TokenResponse start(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return TokenResponse.of(tokens.start(user, id));
    }

    @PostMapping("/tokens/{id}/complete")
    TokenResponse complete(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return TokenResponse.of(tokens.complete(user, id));
    }

    @PostMapping("/tokens/{id}/urgency")
    TokenResponse urgency(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                          @Valid @RequestBody UrgencyRequest b) {
        return TokenResponse.of(tokens.setUrgency(user, id, b.urgency(), b.reason()));
    }

    @PostMapping("/tokens/{id}/reassign")
    TokenResponse reassign(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                           @Valid @RequestBody ReassignRequest b) {
        return TokenResponse.of(tokens.reassign(user, id, b.queueId(), b.reason()));
    }
}
