package com.queueless.appointment.web;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.queueless.appointment.application.AppointmentService;
import com.queueless.appointment.application.AppointmentView;
import com.queueless.appointment.domain.Appointment;
import com.queueless.shared.persistence.Idempotency;
import com.queueless.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class AppointmentController {

    private static final String KEY = "Idempotency-Key";

    private final AppointmentService appointments;
    private final Idempotency idempotency;

    AppointmentController(AppointmentService appointments, Idempotency idempotency) {
        this.appointments = appointments;
        this.idempotency = idempotency;
    }

    @Schema(requiredProperties = {"start", "end"})
    record SlotResponse(Instant start, Instant end) {
    }

    record BookRequest(@Schema(description = "Required for staff, ignored for patients") UUID patientId,
                       @NotNull UUID doctorId, @NotNull UUID consultationTypeId, @NotNull Instant startsAt) {
    }

    record CancelRequest(@Size(max = 200) String reason) {
    }

    record RescheduleRequest(UUID doctorId, @NotNull Instant startsAt) {
    }

    @Schema(requiredProperties = {"id", "status", "startsAt", "endsAt", "patientId", "patientName", "patientNumber",
        "doctorId", "doctorName", "departmentId", "departmentName", "branchId", "branchName", "timezone",
        "consultationTypeId", "visitType", "doctorAway", "actions"})
    record AppointmentResponse(
            UUID id, Appointment.Status status, Instant startsAt, Instant endsAt, UUID patientId, String patientName,
            String patientNumber, String patientPhone, UUID doctorId, String doctorName, UUID departmentId,
            String departmentName, UUID branchId, String branchName, String timezone, UUID consultationTypeId,
            String visitType, Instant offerExpiresAt,
            @Schema(description = "The doctor is no longer available at this time") boolean doctorAway,
            List<AppointmentView.Action> actions) {
        static AppointmentResponse of(AppointmentView view) {
            Appointment a = view.appointment();
            return new AppointmentResponse(a.getId(), a.getStatus(), a.getStartsAt(), a.getEndsAt(), a.getPatientId(),
                    view.patient().fullName(), view.patient().number(), view.patient().phone(), a.getDoctorId(),
                    view.doctorName(), a.getDepartmentId(), view.departmentName(), a.getBranchId(), view.branchName(),
                    view.timezone(), a.getConsultationTypeId(), view.visitType(), a.getOfferExpiresAt(),
                    view.doctorAway(), view.actions());
        }

        static List<AppointmentResponse> all(List<AppointmentView> views) {
            return views.stream().map(AppointmentResponse::of).toList();
        }
    }

    @GetMapping("/slots")
    List<SlotResponse> slots(@RequestParam UUID doctorId, @RequestParam UUID consultationTypeId,
                             @RequestParam LocalDate date) {
        return appointments.slots(doctorId, consultationTypeId, date).stream()
                .map(slot -> new SlotResponse(slot.start(), slot.end())).toList();
    }

    @PostMapping("/appointments")
    @ResponseStatus(HttpStatus.CREATED)
    AppointmentResponse book(@AuthenticationPrincipal CurrentUser user, @RequestHeader(KEY) String key,
                             @Valid @RequestBody BookRequest body) {
        return idempotency.once(user, key, List.of("book", body), AppointmentResponse.class,
                () -> AppointmentResponse.of(appointments.book(user, body.patientId(), body.doctorId(),
                        body.consultationTypeId(), body.startsAt())));
    }

    @GetMapping("/appointments")
    List<AppointmentResponse> ofDay(@AuthenticationPrincipal CurrentUser user, @RequestParam UUID branchId,
                                    @RequestParam LocalDate date, @RequestParam(required = false) UUID doctorId) {
        return AppointmentResponse.all(appointments.ofDay(user, branchId, date, doctorId));
    }

    @GetMapping("/appointments/{id}")
    AppointmentResponse get(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return AppointmentResponse.of(appointments.get(user, id));
    }

    @GetMapping("/me/appointments")
    List<AppointmentResponse> mine(@AuthenticationPrincipal CurrentUser user) {
        return AppointmentResponse.all(appointments.mine(user));
    }

    @GetMapping("/patients/{id}/appointments")
    List<AppointmentResponse> ofPatient(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return AppointmentResponse.all(appointments.ofPatient(user, id));
    }

    @PostMapping("/appointments/{id}/confirm")
    AppointmentResponse confirm(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return AppointmentResponse.of(appointments.confirm(user, id));
    }

    @PostMapping("/appointments/{id}/cancel")
    AppointmentResponse cancel(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                               @Valid @RequestBody CancelRequest body) {
        return AppointmentResponse.of(appointments.cancel(user, id, body.reason()));
    }

    @PostMapping("/appointments/{id}/reschedule")
    AppointmentResponse reschedule(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                                   @RequestHeader(KEY) String key, @Valid @RequestBody RescheduleRequest body) {
        return idempotency.once(user, key, List.of("reschedule", id, body), AppointmentResponse.class,
                () -> AppointmentResponse.of(appointments.reschedule(user, id, body.doctorId(), body.startsAt())));
    }

    @PostMapping("/appointments/{id}/check-in")
    AppointmentResponse checkIn(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                                @RequestHeader(KEY) String key) {
        return idempotency.once(user, key, List.of("check-in", id), AppointmentResponse.class,
                () -> AppointmentResponse.of(appointments.checkIn(user, id)));
    }
}
