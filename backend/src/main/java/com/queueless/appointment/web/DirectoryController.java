package com.queueless.appointment.web;

import java.util.List;
import java.util.UUID;

import com.queueless.branch.api.BranchDirectory;
import com.queueless.branch.api.BranchDirectory.BranchInfo;
import com.queueless.department.api.DepartmentDirectory;
import com.queueless.department.api.DepartmentDirectory.DepartmentInfo;
import com.queueless.department.api.DepartmentDirectory.VisitType;
import com.queueless.doctor.api.DoctorDirectory;
import com.queueless.doctor.api.DoctorDirectory.DoctorInfo;
import com.queueless.organization.api.OrganizationDirectory;
import com.queueless.organization.api.OrganizationDirectory.OrganizationInfo;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.tenancy.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Where people can book. Public: it holds what a hospital prints on its own door. */
@RestController
@RequestMapping("/api/v1/directory/organizations")
class DirectoryController {

    private final OrganizationDirectory organizations;
    private final BranchDirectory branches;
    private final DepartmentDirectory departments;
    private final DoctorDirectory doctors;

    DirectoryController(OrganizationDirectory organizations, BranchDirectory branches, DepartmentDirectory departments,
                        DoctorDirectory doctors) {
        this.organizations = organizations;
        this.branches = branches;
        this.departments = departments;
        this.doctors = doctors;
    }

    @Schema(requiredProperties = {"id", "name", "slug"})
    record HospitalSummary(UUID id, String name, String slug) {
    }

    @Schema(requiredProperties = {"id", "name", "slug", "branches"})
    record HospitalDetail(UUID id, String name, String slug, List<BranchDetail> branches) {
    }

    @Schema(requiredProperties = {"id", "name", "timezone", "departments"})
    record BranchDetail(UUID id, String name, String address, String timezone, List<DepartmentDetail> departments) {
    }

    @Schema(requiredProperties = {"id", "name", "visitTypes", "doctors"})
    record DepartmentDetail(UUID id, String name, List<VisitTypeDetail> visitTypes, List<DoctorDetail> doctors) {
    }

    @Schema(requiredProperties = {"id", "name", "durationMinutes"})
    record VisitTypeDetail(UUID id, String name, int durationMinutes) {
    }

    @Schema(requiredProperties = {"id", "name"})
    record DoctorDetail(UUID id, String name) {
    }

    @GetMapping
    List<HospitalSummary> list() {
        return organizations.active().stream().map(o -> new HospitalSummary(o.id(), o.name(), o.slug())).toList();
    }

    @GetMapping("/{slug}")
    HospitalDetail get(@PathVariable String slug) {
        OrganizationInfo hospital = organizations.activeBySlug(slug)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        return TenantContext.callAs(hospital.id(), () -> {
            List<DepartmentInfo> allDepartments = departments.all();
            List<VisitType> types = departments.visitTypes();
            List<DoctorInfo> allDoctors = doctors.all();
            return new HospitalDetail(hospital.id(), hospital.name(), hospital.slug(),
                    branches.all().stream().filter(BranchInfo::active).map(b -> new BranchDetail(b.id(), b.name(),
                            b.address(), b.zone().getId(), allDepartments.stream()
                                    .filter(d -> d.active() && d.branchId().equals(b.id()))
                                    .map(d -> detail(d, types, allDoctors)).toList())).toList());
        });
    }

    private static DepartmentDetail detail(DepartmentInfo department, List<VisitType> types, List<DoctorInfo> doctors) {
        return new DepartmentDetail(department.id(), department.name(),
                types.stream().filter(t -> t.active() && t.departmentId().equals(department.id()))
                        .map(t -> new VisitTypeDetail(t.id(), t.name(), t.durationMinutes())).toList(),
                doctors.stream().filter(d -> d.active() && d.departmentId().equals(department.id()))
                        .map(d -> new DoctorDetail(d.id(), d.name())).toList());
    }
}
