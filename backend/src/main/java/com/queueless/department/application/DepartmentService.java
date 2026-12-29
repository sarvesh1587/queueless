package com.queueless.department.application;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.branch.api.BranchDirectory;
import com.queueless.department.api.DepartmentDirectory;
import com.queueless.department.domain.ConsultationType;
import com.queueless.department.domain.Department;
import com.queueless.department.persistence.ConsultationTypeRepository;
import com.queueless.department.persistence.DepartmentRepository;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class DepartmentService implements DepartmentDirectory {

    private final DepartmentRepository departments;
    private final ConsultationTypeRepository types;
    private final BranchDirectory branches;
    private final AuditRecorder audit;

    DepartmentService(DepartmentRepository departments, ConsultationTypeRepository types, BranchDirectory branches,
                      AuditRecorder audit) {
        this.departments = departments;
        this.types = types;
        this.branches = branches;
        this.audit = audit;
    }

    @PreAuthorize("hasAuthority('SETUP_VIEW')")
    public List<Department> list(CurrentUser user) {
        return departments.findAllByOrderByName().stream()
                .filter(department -> user.coversBranch(department.getBranchId())).toList();
    }

    @Transactional
    @PreAuthorize("hasAuthority('HOSPITAL_SETUP')")
    public Department create(CurrentUser user, UUID branchId, String name, String code, int noShowAfterMinutes) {
        if (branches.find(branchId).isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        Department saved = departments.saveAndFlush(new Department(branchId, name, code, noShowAfterMinutes));
        audit.record(user.userId(), "DEPARTMENT_CREATED", "DEPARTMENT", saved.getId());
        return saved;
    }

    @Transactional
    @PreAuthorize("hasAuthority('HOSPITAL_SETUP')")
    public Department update(CurrentUser user, UUID id, String name, int noShowAfterMinutes, boolean active, int version) {
        Department department = departments.findInTenant(id).orElseThrow(DepartmentService::notFound);
        checkVersion(department.getVersion(), version);
        department.edit(name, noShowAfterMinutes, active);
        audit.record(user.userId(), "DEPARTMENT_CHANGED", "DEPARTMENT", id);
        return departments.saveAndFlush(department);
    }

    @PreAuthorize("hasAuthority('SETUP_VIEW')")
    public List<ConsultationType> listTypes(CurrentUser user) {
        Set<UUID> visible = list(user).stream().map(Department::getId).collect(Collectors.toSet());
        return types.findAllByOrderByName().stream().filter(t -> visible.contains(t.getDepartmentId())).toList();
    }

    @Transactional
    @PreAuthorize("hasAuthority('HOSPITAL_SETUP')")
    public ConsultationType createType(CurrentUser user, UUID departmentId, String name, int minutes) {
        departments.findInTenant(departmentId).orElseThrow(DepartmentService::notFound);
        ConsultationType saved = types.saveAndFlush(new ConsultationType(departmentId, name, minutes));
        audit.record(user.userId(), "VISIT_TYPE_CREATED", "VISIT_TYPE", saved.getId());
        return saved;
    }

    @Transactional
    @PreAuthorize("hasAuthority('HOSPITAL_SETUP')")
    public ConsultationType updateType(CurrentUser user, UUID id, String name, int minutes, boolean active, int version) {
        ConsultationType type = types.findInTenant(id).orElseThrow(DepartmentService::notFound);
        checkVersion(type.getVersion(), version);
        type.edit(name, minutes, active);
        audit.record(user.userId(), "VISIT_TYPE_CHANGED", "VISIT_TYPE", id);
        return types.saveAndFlush(type);
    }

    @Override
    public List<DepartmentInfo> all() {
        return departments.findAllByOrderByName().stream().map(DepartmentService::info).toList();
    }

    @Override
    public Optional<DepartmentInfo> find(UUID departmentId) {
        return departments.findInTenant(departmentId).map(DepartmentService::info);
    }

    @Override
    public List<VisitType> visitTypes() {
        return types.findAllByOrderByName().stream().map(DepartmentService::info).toList();
    }

    @Override
    public Optional<VisitType> visitType(UUID id) {
        return types.findInTenant(id).map(DepartmentService::info);
    }

    private static DepartmentInfo info(Department d) {
        return new DepartmentInfo(d.getId(), d.getBranchId(), d.getName(), d.getCode(), d.getNoShowAfterMinutes(),
                d.isActive());
    }

    private static VisitType info(ConsultationType t) {
        return new VisitType(t.getId(), t.getDepartmentId(), t.getName(), t.getDurationMinutes(), t.isActive());
    }

    private static void checkVersion(int current, int seen) {
        if (current != seen) {
            throw new BusinessException(ErrorCode.STALE_VERSION);
        }
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }
}
