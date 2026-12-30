package com.queueless.auth.web;

import java.util.List;
import java.util.UUID;

import com.queueless.auth.application.StaffService;
import com.queueless.auth.application.UserAdministration;
import com.queueless.auth.domain.AppUser;
import com.queueless.shared.security.CurrentUser;
import com.queueless.shared.web.Phones;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class StaffController {

    private final StaffService staff;
    private final UserAdministration administration;

    StaffController(StaffService staff, UserAdministration administration) {
        this.staff = staff;
        this.administration = administration;
    }

    @Schema(requiredProperties = {"id", "userId", "fullName", "email", "role", "canSetUrgency"})
    record StaffResponse(UUID id, UUID userId, String fullName, String email, String phone, MeController.Role role,
                         UUID branchId, String branchName, boolean canSetUrgency) {
        static StaffResponse of(StaffService.StaffMember member) {
            return new StaffResponse(member.assignment().getId(), member.user().getId(), member.user().getFullName(),
                    member.user().getEmail(), member.user().getPhone(),
                    MeController.Role.valueOf(member.assignment().getRoleCode()), member.assignment().getBranchId(),
                    member.branchName(), member.assignment().canSetUrgency());
        }
    }

    record AddStaffRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 2, max = 120) String fullName,
            @Pattern(regexp = Phones.PATTERN, message = Phones.MESSAGE) String phone,
            @NotNull MeController.Role role, UUID branchId, boolean canSetUrgency) {
    }

    record UrgencyRightRequest(@NotNull Boolean canSetUrgency) {
    }

    @Schema(requiredProperties = {"id", "fullName", "email", "status", "twoFactor"})
    record AccountResponse(UUID id, String fullName, String email, AppUser.Status status, boolean twoFactor) {
    }

    record AccountStatusRequest(@NotNull AppUser.Status status) {
    }

    @GetMapping("/staff")
    List<StaffResponse> list(@AuthenticationPrincipal CurrentUser user) {
        return staff.list(user).stream().map(StaffResponse::of).toList();
    }

    @PostMapping("/staff")
    @ResponseStatus(HttpStatus.CREATED)
    StaffResponse add(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody AddStaffRequest body) {
        return StaffResponse.of(staff.add(user, body.email(), body.fullName(), body.phone(), body.role().name(),
                body.branchId(), body.canSetUrgency()));
    }

    @PatchMapping("/staff/{id}")
    StaffResponse update(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                         @Valid @RequestBody UrgencyRightRequest body) {
        return StaffResponse.of(staff.setUrgencyRight(user, id, body.canSetUrgency()));
    }

    @DeleteMapping("/staff/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        staff.remove(user, id);
    }

    @PostMapping("/staff/{id}/invite")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void inviteAgain(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        staff.inviteAgain(user, id);
    }

    @GetMapping("/platform/users")
    List<AccountResponse> findAccounts(@RequestParam @NotBlank String email) {
        return administration.find(email).stream().map(this::toAccount).toList();
    }

    @PatchMapping("/platform/users/{id}/status")
    AccountResponse changeAccount(@AuthenticationPrincipal CurrentUser admin, @PathVariable UUID id,
                                  @Valid @RequestBody AccountStatusRequest body) {
        return toAccount(administration.changeStatus(admin, id, body.status()));
    }

    @DeleteMapping("/platform/users/{id}/two-factor")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void turnOffTwoFactor(@AuthenticationPrincipal CurrentUser admin, @PathVariable UUID id) {
        administration.turnOffTwoFactor(admin, id);
    }

    private AccountResponse toAccount(AppUser user) {
        return new AccountResponse(user.getId(), user.getFullName(), user.getEmail(), user.getStatus(),
                administration.hasTwoFactor(user));
    }
}
