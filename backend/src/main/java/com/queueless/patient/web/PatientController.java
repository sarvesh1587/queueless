package com.queueless.patient.web;

import java.util.UUID;

import com.queueless.patient.application.PatientService;
import com.queueless.patient.domain.Patient;
import com.queueless.shared.security.CurrentUser;
import com.queueless.shared.web.PageResponse;
import com.queueless.shared.web.Phones;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
class PatientController {

    private final PatientService patients;

    PatientController(PatientService patients) {
        this.patients = patients;
    }

    @Schema(requiredProperties = {"id", "patientNumber", "fullName", "hasLogin", "version"})
    record PatientResponse(UUID id, String patientNumber, String fullName, String phone, Integer birthYear,
                           Patient.Sex sex, boolean hasLogin, int version) {
        static PatientResponse of(Patient p) {
            return new PatientResponse(p.getId(), p.getPatientNumber(), p.getFullName(), p.getPhone(), p.getBirthYear(),
                    p.getSex(), p.getUserId() != null, p.getVersion());
        }
    }

    record RegisterPatientRequest(
            @NotBlank @Size(min = 2, max = 120) String fullName,
            @Pattern(regexp = Phones.PATTERN, message = Phones.MESSAGE) String phone,
            @Min(1900) @Max(2100) Integer birthYear, Patient.Sex sex) {
    }

    record UpdatePatientRequest(
            @NotBlank @Size(min = 2, max = 120) String fullName,
            @Pattern(regexp = Phones.PATTERN, message = Phones.MESSAGE) String phone,
            @Min(1900) @Max(2100) Integer birthYear, Patient.Sex sex, @NotNull Integer version) {
    }

    @Schema(requiredProperties = {"code"})
    record LinkCodeResponse(@Schema(description = "Works once, for 15 minutes") String code) {
    }

    record JoinHospitalRequest(@NotNull UUID organizationId) {
    }

    record LinkPatientRequest(@NotNull UUID organizationId, @NotBlank @Size(max = 20) String code) {
    }

    @GetMapping("/patients")
    PageResponse<PatientResponse> search(@AuthenticationPrincipal CurrentUser user,
                                         @RequestParam @NotBlank @Size(min = 2, max = 100) String query,
                                         @RequestParam(defaultValue = "0") @Min(0) int page,
                                         @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.of(patients.search(user, query, PageRequest.of(page, size)), PatientResponse::of);
    }

    @PostMapping("/patients")
    @ResponseStatus(HttpStatus.CREATED)
    PatientResponse register(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody RegisterPatientRequest b) {
        return PatientResponse.of(patients.register(user, b.fullName(), Phones.clean(b.phone()), b.birthYear(), b.sex()));
    }

    @GetMapping("/patients/{id}")
    PatientResponse get(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return PatientResponse.of(patients.open(user, id));
    }

    @PatchMapping("/patients/{id}")
    PatientResponse update(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                           @Valid @RequestBody UpdatePatientRequest b) {
        return PatientResponse.of(patients.update(user, id, b.fullName(), Phones.clean(b.phone()), b.birthYear(),
                b.sex(), b.version()));
    }

    @PostMapping("/patients/{id}/link-code")
    @ResponseStatus(HttpStatus.CREATED)
    LinkCodeResponse linkCode(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return new LinkCodeResponse(patients.issueLinkCode(user, id));
    }

    /** Adds the patient role at a hospital. The client then switches to it with POST /me/context. */
    @PostMapping("/me/hospitals")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void joinHospital(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody JoinHospitalRequest body) {
        patients.joinHospital(user, body.organizationId());
    }

    @PostMapping("/me/patient-links")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void link(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody LinkPatientRequest body) {
        patients.redeemLinkCode(user, body.organizationId(), body.code());
    }
}
