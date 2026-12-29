package com.queueless.organization.web;

import java.time.Instant;
import java.util.UUID;

import com.queueless.organization.api.PlatformSettings;
import com.queueless.organization.application.OrganizationService;
import com.queueless.organization.application.PlatformSettingsService;
import com.queueless.organization.domain.Organization;
import com.queueless.shared.security.CurrentUser;
import com.queueless.shared.web.PageResponse;
import com.queueless.shared.web.Phones;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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
class OrganizationController {

    private final OrganizationService organizations;
    private final PlatformSettingsService settings;

    OrganizationController(OrganizationService organizations, PlatformSettingsService settings) {
        this.organizations = organizations;
        this.settings = settings;
    }

    record HospitalApplicationRequest(
            @NotBlank @Size(min = 2, max = 160) String hospitalName,
            @NotBlank @Size(min = 2, max = 120) String contactName,
            @NotBlank @Email @Size(max = 254) String email,
            @Pattern(regexp = Phones.PATTERN, message = Phones.MESSAGE) String phone) {
    }

    @Schema(requiredProperties = {"id", "name", "slug", "status", "version", "createdAt"})
    record OrganizationResponse(UUID id, String name, String slug, Organization.Status status, String contactName,
                                String contactEmail, String contactPhone, Instant createdAt, int version) {
        static OrganizationResponse of(Organization o) {
            return new OrganizationResponse(o.getId(), o.getName(), o.getSlug(), o.getStatus(), o.getContactName(),
                    o.getContactEmail(), o.getContactPhone(), o.getCreatedAt(), o.getVersion());
        }
    }

    record OrganizationStatusRequest(@NotNull Organization.Status status, @NotNull Integer version) {
    }

    @Schema(requiredProperties = {"applicationsOpen", "bookingHorizonDays", "reminderLeadHours", "offerMinutes", "version"})
    record PlatformSettingsBody(
            @NotNull Boolean applicationsOpen,
            @NotNull @Min(1) @Max(365) Integer bookingHorizonDays,
            @NotNull @Min(1) @Max(168) Integer reminderLeadHours,
            @NotNull @Min(5) @Max(720) Integer offerMinutes,
            @NotNull Integer version) {
        static PlatformSettingsBody of(PlatformSettings.Values v) {
            return new PlatformSettingsBody(v.applicationsOpen(), v.bookingHorizonDays(), v.reminderLeadHours(),
                    v.offerMinutes(), v.version());
        }
    }

    @PostMapping("/organizations/applications")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void apply(@Valid @RequestBody HospitalApplicationRequest body, HttpServletRequest request) {
        organizations.apply(body.hospitalName(), body.contactName(), body.email(), Phones.clean(body.phone()),
                request.getRemoteAddr());
    }

    @GetMapping("/platform/organizations")
    PageResponse<OrganizationResponse> list(@RequestParam(required = false) Organization.Status status,
                                            @RequestParam(defaultValue = "0") @Min(0) int page,
                                            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.of(organizations.list(status,
                PageRequest.of(page, size, Sort.by("createdAt").descending())), OrganizationResponse::of);
    }

    @PatchMapping("/platform/organizations/{id}/status")
    OrganizationResponse changeStatus(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                                      @Valid @RequestBody OrganizationStatusRequest body) {
        return OrganizationResponse.of(organizations.changeStatus(user, id, body.status(), body.version()));
    }

    @GetMapping("/platform/settings")
    @PreAuthorize("hasAuthority('PLATFORM_MANAGE')")
    PlatformSettingsBody settings() {
        return PlatformSettingsBody.of(settings.current());
    }

    @PutMapping("/platform/settings")
    PlatformSettingsBody updateSettings(@AuthenticationPrincipal CurrentUser user,
                                        @Valid @RequestBody PlatformSettingsBody body) {
        return PlatformSettingsBody.of(settings.update(user, new PlatformSettings.Values(body.applicationsOpen(),
                body.bookingHorizonDays(), body.reminderLeadHours(), body.offerMinutes(), body.version())));
    }
}
