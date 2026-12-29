package com.queueless.branch.web;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import com.queueless.branch.application.BranchService;
import com.queueless.branch.domain.Branch;
import com.queueless.branch.domain.BranchHoliday;
import com.queueless.branch.domain.BranchHours;
import com.queueless.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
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
@RequestMapping("/api/v1/branches")
class BranchController {

    private final BranchService branches;

    BranchController(BranchService branches) {
        this.branches = branches;
    }

    @Schema(requiredProperties = {"id", "name", "code", "timezone", "active", "version"})
    record BranchResponse(UUID id, String name, String code, String timezone, String address, boolean active,
                          int version) {
        static BranchResponse of(Branch branch) {
            return new BranchResponse(branch.getId(), branch.getName(), branch.getCode(), branch.getTimezone(),
                    branch.getAddress(), branch.isActive(), branch.getVersion());
        }
    }

    record CreateBranchRequest(
            @NotBlank @Size(min = 2, max = 160) String name,
            @NotNull @Pattern(regexp = "[A-Z0-9]{1,10}", message = "Use 1 to 10 capital letters or digits.") String code,
            @NotBlank @Size(max = 60) String timezone,
            @Size(max = 300) String address) {
    }

    record UpdateBranchRequest(
            @NotBlank @Size(min = 2, max = 160) String name, @NotBlank @Size(max = 60) String timezone,
            @Size(max = 300) String address, @NotNull Boolean active, @NotNull Integer version) {
    }

    @Schema(requiredProperties = {"weekday", "opens", "closes"})
    record OpeningHours(@NotNull @Min(1) @Max(7) @Schema(description = "1 is Monday, 7 is Sunday") Integer weekday,
                        @NotNull @Schema(type = "string", example = "09:00") LocalTime opens,
                        @NotNull @Schema(type = "string", example = "18:00") LocalTime closes) {
        static OpeningHours of(BranchHours day) {
            return new OpeningHours(day.getWeekday(), day.getOpens(), day.getCloses());
        }
    }

    @Schema(requiredProperties = {"days"})
    record OpeningHoursBody(@NotNull @Size(max = 7) List<@Valid @NotNull OpeningHours> days) {
    }

    record HolidayRequest(@NotNull LocalDate date, @NotBlank @Size(min = 2, max = 120) String name) {
    }

    @Schema(requiredProperties = {"id", "date", "name"})
    record HolidayResponse(UUID id, LocalDate date, String name) {
        static HolidayResponse of(BranchHoliday holiday) {
            return new HolidayResponse(holiday.getId(), holiday.getHolidayDate(), holiday.getName());
        }
    }

    @GetMapping
    List<BranchResponse> list(@AuthenticationPrincipal CurrentUser user) {
        return branches.list(user).stream().map(BranchResponse::of).toList();
    }

    @GetMapping("/{id}")
    BranchResponse get(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return BranchResponse.of(branches.get(user, id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    BranchResponse create(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody CreateBranchRequest body) {
        return BranchResponse.of(branches.create(user, body.name(), body.code(), body.timezone(), body.address()));
    }

    @PatchMapping("/{id}")
    BranchResponse update(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                          @Valid @RequestBody UpdateBranchRequest body) {
        return BranchResponse.of(branches.update(user, id, body.name(), body.timezone(), body.address(), body.active(),
                body.version()));
    }

    @GetMapping("/{id}/hours")
    OpeningHoursBody hours(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return new OpeningHoursBody(branches.hours(user, id).stream().map(OpeningHours::of).toList());
    }

    @PutMapping("/{id}/hours")
    OpeningHoursBody replaceHours(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                                  @Valid @RequestBody OpeningHoursBody body) {
        List<BranchService.Day> days = body.days().stream()
                .map(day -> new BranchService.Day(day.weekday(), day.opens(), day.closes())).toList();
        return new OpeningHoursBody(branches.replaceHours(user, id, days).stream().map(OpeningHours::of).toList());
    }

    @GetMapping("/{id}/holidays")
    List<HolidayResponse> holidays(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return branches.holidays(user, id).stream().map(HolidayResponse::of).toList();
    }

    @PostMapping("/{id}/holidays")
    @ResponseStatus(HttpStatus.CREATED)
    HolidayResponse addHoliday(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                               @Valid @RequestBody HolidayRequest body) {
        return HolidayResponse.of(branches.addHoliday(user, id, body.date(), body.name()));
    }

    @DeleteMapping("/{id}/holidays/{holidayId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeHoliday(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id, @PathVariable UUID holidayId) {
        branches.removeHoliday(user, id, holidayId);
    }
}
