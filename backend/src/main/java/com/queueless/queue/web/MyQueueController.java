package com.queueless.queue.web;

import java.util.List;
import java.util.UUID;

import com.queueless.queue.application.PatientQueueService;
import com.queueless.queue.application.PatientQueueService.JoinableQueue;
import com.queueless.queue.application.PatientQueueService.MyToken;
import com.queueless.queue.application.PatientQueueService.PastVisit;
import com.queueless.queue.application.TokenService;
import com.queueless.shared.persistence.Idempotency;
import com.queueless.shared.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
class MyQueueController {

    private final PatientQueueService queues;
    private final TokenService tokens;
    private final Idempotency idempotency;

    MyQueueController(PatientQueueService queues, TokenService tokens, Idempotency idempotency) {
        this.queues = queues;
        this.tokens = tokens;
        this.idempotency = idempotency;
    }

    record JoinRequest(@NotNull UUID queueId) {
    }

    record FeedbackRequest(@NotNull @Min(1) @Max(5) Integer rating, @Size(max = 1000) String comment) {
    }

    @GetMapping("/tokens")
    List<MyToken> active(@AuthenticationPrincipal CurrentUser user) {
        return queues.active(user);
    }

    @GetMapping("/queues")
    List<JoinableQueue> joinable(@AuthenticationPrincipal CurrentUser user) {
        return queues.joinable(user);
    }

    @GetMapping("/visits")
    List<PastVisit> visits(@AuthenticationPrincipal CurrentUser user) {
        return queues.past(user);
    }

    @PostMapping("/tokens")
    @ResponseStatus(HttpStatus.CREATED)
    TokenController.TokenResponse join(@AuthenticationPrincipal CurrentUser user,
                                       @RequestHeader("Idempotency-Key") String key,
                                       @Valid @RequestBody JoinRequest body) {
        return idempotency.once(user, key, List.of("join", body), TokenController.TokenResponse.class,
                () -> TokenController.TokenResponse.of(tokens.joinRemotely(user, body.queueId())));
    }

    @PostMapping("/tokens/{id}/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void leave(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        tokens.leave(user, id);
    }

    @PostMapping("/tokens/{id}/feedback")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void feedback(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                  @Valid @RequestBody FeedbackRequest body) {
        queues.rate(user, id, body.rating(), body.comment());
    }
}
