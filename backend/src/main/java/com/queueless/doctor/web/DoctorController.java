package com.queueless.doctor.web;

import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import com.queueless.doctor.api.DoctorDirectory.WorkingPeriod;
import com.queueless.doctor.application.DoctorService;
import com.queueless.doctor.domain.Doctor;
import com.queueless.doctor.domain.DoctorSchedule;
import com.queueless.doctor.domain.DoctorTimeOff;
import com.queueless.shared.security.CurrentUser;
import com.queueless.shared.web.Phones;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/doctors")
class DoctorController {

    private final DoctorService doctors;

    DoctorController(DoctorService doctors) {
        this.doctors = doctors;
    }

    @Schema(requiredProperties = {"id", "departmentId", "displayName", "active", "version"})
    record DoctorResponse(UUID id, UUID departmentId, String displayName, String registrationNo, boolean active,
                          int version) {
        static DoctorResponse of(Doctor d) {
            return new DoctorResponse(d.getId(), d.getDepartmentId(), d.getDisplayName(), d.getRegistrationNo(),
                    d.isActive(), d.getVersion());
        }
    }

    record CreateDoctorRequest(
            @NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(min = 2, max = 120) String fullName,
            @Pattern(regexp = Phones.PATTERN, message = Phones.MESSAGE) String phone, @NotNull UUID departmentId,
            @NotBlank @Size(min = 2, max = 120) String displayName, @Size(max = 60) String registrationNo) {
    }

    record UpdateDoctorRequest(
            @NotNull UUID departmentId, @NotBlank @Size(min = 2, max = 120) String displayName,
            @Size(max = 60) String registrationNo, @NotNull Boolean active, @NotNull Integer version) {
    }

    @Schema(requiredProperties = {"weekday", "starts", "ends", "walkInShare"})
    record Shift(@NotNull @Min(1) @Max(7) Integer weekday,
                 @NotNull @Schema(type = "string", example = "09:00") LocalTime starts,
                 @NotNull @Schema(type = "string", example = "13:00") LocalTime ends,
                 @NotNull @Min(0) @Max(100)
                 @Schema(description = "Percentage kept free of bookings, for walk-ins") Integer walkInShare) {
        static Shift of(DoctorSchedule s) {
            return new Shift(s.getWeekday(), s.getStarts(), s.getEnds(), s.getWalkInShare());
        }
    }

    @Schema(requiredProperties = {"shifts"})
    record ScheduleBody(@NotNull @Size(max = 50) List<@Valid @NotNull Shift> shifts) {
    }

    record TimeOffRequest(@NotNull Instant startsAt, @NotNull Instant endsAt, @Size(max = 200) String reason) {
    }

    @Schema(requiredProperties = {"id", "startsAt", "endsAt"})
    record TimeOffResponse(UUID id, Instant startsAt, Instant endsAt, String reason) {
        static TimeOffResponse of(DoctorTimeOff t) {
            return new TimeOffResponse(t.getId(), t.getStartsAt(), t.getEndsAt(), t.getReason());
        }
    }

    @Schema(requiredProperties = {"start", "end"})
    record Period(Instant start, Instant end) {
        static Period of(WorkingPeriod period) {
            return new Period(period.start(), period.end());
        }
    }

    @Schema(requiredProperties = {"doctorId", "departmentId", "displayName", "presence", "periods"})
    record DoctorTodayResponse(UUID doctorId, UUID departmentId, String displayName, DoctorService.Presence presence,
                               Instant until, List<Period> periods) {
    }

    @GetMapping
    List<DoctorResponse> list(@AuthenticationPrincipal CurrentUser user) {
        return doctors.list(user).stream().map(DoctorResponse::of).toList();
    }

    @GetMapping("/today")
    List<DoctorTodayResponse> today(@AuthenticationPrincipal CurrentUser user) {
        return doctors.today(user).stream().map(t -> new DoctorTodayResponse(t.doctor().getId(),
                t.doctor().getDepartmentId(), t.doctor().getDisplayName(), t.presence(), t.until(),
                t.periods().stream().map(Period::of).toList())).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    DoctorResponse create(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody CreateDoctorRequest b) {
        return DoctorResponse.of(doctors.create(user, b.email(), b.fullName(), b.phone(), b.departmentId(),
                b.displayName(), b.registrationNo()));
    }

    @PatchMapping("/{id}")
    DoctorResponse update(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                          @Valid @RequestBody UpdateDoctorRequest b) {
        return DoctorResponse.of(doctors.update(user, id, b.departmentId(), b.displayName(), b.registrationNo(),
                b.active(), b.version()));
    }

    @GetMapping("/{id}/schedule")
    ScheduleBody schedule(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return new ScheduleBody(doctors.schedule(user, id).stream().map(Shift::of).toList());
    }

    @PutMapping("/{id}/schedule")
    ScheduleBody replaceSchedule(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                                 @Valid @RequestBody ScheduleBody body) {
        List<DoctorService.Shift> shifts = body.shifts().stream()
                .map(s -> new DoctorService.Shift(s.weekday(), s.starts(), s.ends(), s.walkInShare())).toList();
        return new ScheduleBody(doctors.replaceSchedule(user, id, shifts).stream().map(Shift::of).toList());
    }

    @GetMapping("/{id}/time-off")
    List<TimeOffResponse> timeOff(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return doctors.timeOff(user, id).stream().map(TimeOffResponse::of).toList();
    }

    @PostMapping("/{id}/time-off")
    @ResponseStatus(HttpStatus.CREATED)
    TimeOffResponse addTimeOff(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                               @Valid @RequestBody TimeOffRequest body) {
        return TimeOffResponse.of(doctors.addTimeOff(user, id, body.startsAt(), body.endsAt(), body.reason()));
    }

    @DeleteMapping("/{id}/time-off/{timeOffId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeTimeOff(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id, @PathVariable UUID timeOffId) {
        doctors.removeTimeOff(user, id, timeOffId);
    }
}
