package com.queueless.department.web;

import java.util.List;
import java.util.UUID;

import com.queueless.department.application.DepartmentService;
import com.queueless.department.domain.ConsultationType;
import com.queueless.department.domain.Department;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class DepartmentController {

    private final DepartmentService departments;

    DepartmentController(DepartmentService departments) {
        this.departments = departments;
    }

    @Schema(requiredProperties = {"id", "branchId", "name", "code", "noShowAfterMinutes", "active", "version"})
    record DepartmentResponse(UUID id, UUID branchId, String name, String code, int noShowAfterMinutes, boolean active,
                              int version) {
        static DepartmentResponse of(Department d) {
            return new DepartmentResponse(d.getId(), d.getBranchId(), d.getName(), d.getCode(),
                    d.getNoShowAfterMinutes(), d.isActive(), d.getVersion());
        }
    }

    record CreateDepartmentRequest(
            @NotNull UUID branchId, @NotBlank @Size(min = 2, max = 120) String name,
            @NotNull @Pattern(regexp = "[A-Z0-9]{1,10}", message = "Use 1 to 10 capital letters or digits.") String code,
            @NotNull @Min(5) @Max(240) Integer noShowAfterMinutes) {
    }

    record UpdateDepartmentRequest(
            @NotBlank @Size(min = 2, max = 120) String name, @NotNull @Min(5) @Max(240) Integer noShowAfterMinutes,
            @NotNull Boolean active, @NotNull Integer version) {
    }

    @Schema(requiredProperties = {"id", "departmentId", "name", "durationMinutes", "active", "version"})
    record ConsultationTypeResponse(UUID id, UUID departmentId, String name, int durationMinutes, boolean active,
                                    int version) {
        static ConsultationTypeResponse of(ConsultationType t) {
            return new ConsultationTypeResponse(t.getId(), t.getDepartmentId(), t.getName(), t.getDurationMinutes(),
                    t.isActive(), t.getVersion());
        }
    }

    record CreateConsultationTypeRequest(@NotNull UUID departmentId, @NotBlank @Size(min = 2, max = 120) String name,
                                         @NotNull @Min(5) @Max(240) Integer durationMinutes) {
    }

    record UpdateConsultationTypeRequest(@NotBlank @Size(min = 2, max = 120) String name,
                                         @NotNull @Min(5) @Max(240) Integer durationMinutes,
                                         @NotNull Boolean active, @NotNull Integer version) {
    }

    @GetMapping("/departments")
    List<DepartmentResponse> list(@AuthenticationPrincipal CurrentUser user) {
        return departments.list(user).stream().map(DepartmentResponse::of).toList();
    }

    @PostMapping("/departments")
    @ResponseStatus(HttpStatus.CREATED)
    DepartmentResponse create(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody CreateDepartmentRequest b) {
        return DepartmentResponse.of(departments.create(user, b.branchId(), b.name(), b.code(), b.noShowAfterMinutes()));
    }

    @PatchMapping("/departments/{id}")
    DepartmentResponse update(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                              @Valid @RequestBody UpdateDepartmentRequest b) {
        return DepartmentResponse.of(departments.update(user, id, b.name(), b.noShowAfterMinutes(), b.active(), b.version()));
    }

    @GetMapping("/consultation-types")
    List<ConsultationTypeResponse> types(@AuthenticationPrincipal CurrentUser user) {
        return departments.listTypes(user).stream().map(ConsultationTypeResponse::of).toList();
    }

    @PostMapping("/consultation-types")
    @ResponseStatus(HttpStatus.CREATED)
    ConsultationTypeResponse createType(@AuthenticationPrincipal CurrentUser user,
                                        @Valid @RequestBody CreateConsultationTypeRequest b) {
        return ConsultationTypeResponse.of(departments.createType(user, b.departmentId(), b.name(), b.durationMinutes()));
    }

    @PatchMapping("/consultation-types/{id}")
    ConsultationTypeResponse updateType(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                                        @Valid @RequestBody UpdateConsultationTypeRequest b) {
        return ConsultationTypeResponse.of(
                departments.updateType(user, id, b.name(), b.durationMinutes(), b.active(), b.version()));
    }
}
