package com.queueless.auth.web;

import java.util.List;
import java.util.UUID;

import com.queueless.auth.application.EmailVerificationService;
import com.queueless.auth.application.ProfileService;
import com.queueless.auth.application.RoleContext;
import com.queueless.auth.application.SessionService;
import com.queueless.auth.application.TwoFactorService;
import com.queueless.auth.domain.AppUser;
import com.queueless.shared.security.CurrentUser;
import com.queueless.shared.web.Phones;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
class MeController {

    private final ProfileService profiles;
    private final SessionService sessions;
    private final EmailVerificationService verification;
    private final TwoFactorService twoFactor;

    MeController(ProfileService profiles, SessionService sessions, EmailVerificationService verification,
                 TwoFactorService twoFactor) {
        this.profiles = profiles;
        this.verification = verification;
        this.twoFactor = twoFactor;
        this.sessions = sessions;
    }

    @Schema(requiredProperties = {"id", "email", "emailVerified", "twoFactor", "fullName", "version", "permissions", "contexts"})
    record MeResponse(UUID id, String email, boolean emailVerified, boolean twoFactor, String fullName,
                      String phone, int version,
                      @Schema(description = "The role in use. Absent when the person holds none.")
                      UUID activeAssignmentId,
                      List<String> permissions, List<ContextResponse> contexts) {
    }

    @Schema(requiredProperties = {"assignmentId", "role"})
    record ContextResponse(UUID assignmentId, Role role, UUID organizationId, String organizationName, String branchName) {
    }

    enum Role { SUPER_ADMIN, HOSPITAL_ADMIN, BRANCH_MANAGER, RECEPTIONIST, DOCTOR, PATIENT }

    record UpdateProfileRequest(
            @NotBlank @Size(min = 2, max = 120) String fullName,
            @Pattern(regexp = Phones.PATTERN, message = Phones.MESSAGE) String phone,
            @NotNull Integer version) {
    }

    record SwitchContextRequest(@NotNull UUID assignmentId) {
    }

    @GetMapping
    MeResponse me(@AuthenticationPrincipal CurrentUser current) {
        return respond(current);
    }

    @PatchMapping
    MeResponse update(@AuthenticationPrincipal CurrentUser current, @Valid @RequestBody UpdateProfileRequest body) {
        profiles.update(current.userId(), body.fullName(), body.phone(), body.version());
        return respond(current);
    }

    /** Takes effect from the next request, so the client reads GET /me again. */
    @PostMapping("/context")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void switchContext(@AuthenticationPrincipal CurrentUser current, @Valid @RequestBody SwitchContextRequest body) {
        sessions.switchContext(current, body.assignmentId());
    }

    @PostMapping("/email-confirmation")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void sendConfirmation(@AuthenticationPrincipal CurrentUser current) {
        verification.sendAgain(current.userId());
    }

    @Schema(requiredProperties = {"on", "recoveryCodesLeft"})
    record TwoFactorState(boolean on, int recoveryCodesLeft) {
    }

    record PasswordRequest(@NotBlank @Size(max = 200) String password) {
    }

    @Schema(requiredProperties = {"secret", "uri"})
    record TwoFactorSetup(String secret, String uri) {
    }

    record CodeRequest(@NotBlank @Size(max = 40) String code) {
    }

    @Schema(requiredProperties = "recoveryCodes")
    record RecoveryCodes(List<String> recoveryCodes) {
    }

    record TurnOffRequest(@NotBlank @Size(max = 200) String password, @NotBlank @Size(max = 40) String code) {
    }

    @GetMapping("/two-factor")
    TwoFactorState twoFactor(@AuthenticationPrincipal CurrentUser current) {
        return new TwoFactorState(twoFactor.isOn(current.userId()), twoFactor.recoveryCodesLeft(current.userId()));
    }

    /** Nothing changes at sign-in until the first code is confirmed. */
    @PostMapping("/two-factor/setup")
    TwoFactorSetup setUpTwoFactor(@AuthenticationPrincipal CurrentUser current,
                                  @Valid @RequestBody PasswordRequest body) {
        TwoFactorService.Setup setup = twoFactor.begin(current.userId(), body.password());
        return new TwoFactorSetup(setup.secret(), setup.uri());
    }

    @PostMapping("/two-factor/confirm")
    RecoveryCodes confirmTwoFactor(@AuthenticationPrincipal CurrentUser current, @Valid @RequestBody CodeRequest body) {
        return new RecoveryCodes(twoFactor.confirm(current.userId(), body.code()));
    }

    @PostMapping("/two-factor/turn-off")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void turnOffTwoFactor(@AuthenticationPrincipal CurrentUser current, @Valid @RequestBody TurnOffRequest body) {
        twoFactor.turnOff(current.userId(), body.password(), body.code());
    }

    private MeResponse respond(CurrentUser current) {
        AppUser user = profiles.user(current.userId());
        return new MeResponse(user.getId(), user.getEmail(), user.isEmailVerified(),
                twoFactor.isOn(user.getId()), user.getFullName(), user.getPhone(), user.getVersion(),
                current.assignmentId(), current.permissions().stream().sorted().toList(),
                profiles.contexts(current.userId()).stream().map(MeController::toResponse).toList());
    }

    private static ContextResponse toResponse(RoleContext context) {
        return new ContextResponse(context.assignmentId(), Role.valueOf(context.role()),
                context.organizationId(), context.organizationName(), context.branchName());
    }
}
