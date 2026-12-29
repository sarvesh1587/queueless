package com.queueless.appointment.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.queueless.appointment.application.WaitlistService;
import com.queueless.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class WaitlistController {

    private final WaitlistService waitlist;

    WaitlistController(WaitlistService waitlist) {
        this.waitlist = waitlist;
    }

    record JoinWaitlistRequest(@Schema(description = "Required for staff, ignored for patients") UUID patientId,
                               @NotNull UUID consultationTypeId,
                               @Schema(description = "Empty for any doctor of the department") UUID doctorId,
                               @NotNull LocalDate dateFrom, @NotNull LocalDate dateTo) {
    }

    @GetMapping("/me/waitlist")
    List<WaitlistService.Entry> mine(@AuthenticationPrincipal CurrentUser user) {
        return waitlist.mine(user);
    }

    @GetMapping("/waitlist")
    List<WaitlistService.Entry> ofBranch(@AuthenticationPrincipal CurrentUser user, @RequestParam UUID branchId) {
        return waitlist.ofBranch(user, branchId);
    }

    @PostMapping("/waitlist")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void join(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody JoinWaitlistRequest b) {
        waitlist.join(user, b.patientId(), b.consultationTypeId(), b.doctorId(), b.dateFrom(), b.dateTo());
    }

    @DeleteMapping("/waitlist/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void leave(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        waitlist.leave(user, id);
    }

    @PostMapping("/appointments/{id}/accept-offer")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void accept(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        waitlist.accept(user, id);
    }

    @PostMapping("/appointments/{id}/decline-offer")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void decline(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        waitlist.decline(user, id);
    }
}
