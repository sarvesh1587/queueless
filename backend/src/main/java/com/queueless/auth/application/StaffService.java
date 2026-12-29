package com.queueless.auth.application;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.auth.domain.AppUser;
import com.queueless.auth.domain.RoleAssignment;
import com.queueless.auth.persistence.AppUserRepository;
import com.queueless.auth.persistence.RoleAssignmentRepository;
import com.queueless.branch.api.BranchDirectory;
import com.queueless.organization.api.OrganizationDirectory;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who works at a hospital, and as what. A hospital decides about its own roles only; the account itself belongs to
 * the person and may be used elsewhere. Doctors appear here but are added by the doctor module.
 */
@Service
@PreAuthorize("hasAuthority('STAFF_MANAGE')")
public class StaffService {

    private static final Set<String> STAFF = Set.of("HOSPITAL_ADMIN", "BRANCH_MANAGER", "RECEPTIONIST", "DOCTOR");
    private static final Set<String> BRANCH_ROLES = Set.of("BRANCH_MANAGER", "RECEPTIONIST");

    private final RoleAssignmentRepository assignments;
    private final AppUserRepository users;
    private final AccountsService accounts;
    private final BranchDirectory branches;
    private final OrganizationDirectory organizations;
    private final AuditRecorder audit;

    StaffService(RoleAssignmentRepository assignments, AppUserRepository users, AccountsService accounts,
                 BranchDirectory branches, OrganizationDirectory organizations, AuditRecorder audit) {
        this.assignments = assignments;
        this.users = users;
        this.accounts = accounts;
        this.branches = branches;
        this.organizations = organizations;
        this.audit = audit;
    }

    public record StaffMember(RoleAssignment assignment, AppUser user, String branchName) {
    }

    @Transactional(readOnly = true)
    public List<StaffMember> list(CurrentUser user) {
        List<RoleAssignment> held = assignments
                .findByOrganizationIdAndRoleCodeInOrderByCreatedAt(user.organizationId(), STAFF).stream()
                .filter(a -> user.branchId() == null || user.branchId().equals(a.getBranchId())).toList();
        Map<UUID, AppUser> people = users.findAllById(held.stream().map(RoleAssignment::getUserId).toList()).stream()
                .collect(Collectors.toMap(AppUser::getId, Function.identity()));
        Map<UUID, String> branchNames = branches.names();
        return held.stream().map(a -> new StaffMember(a, people.get(a.getUserId()), branchName(a, branchNames))).toList();
    }

    @Transactional
    public StaffMember add(CurrentUser user, String email, String fullName, String phone, String role, UUID branchId,
                           boolean canSetUrgency) {
        if ("DOCTOR".equals(role) || !STAFF.contains(role)) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "Add doctors on the Doctors page.");
        }
        UUID branch = "HOSPITAL_ADMIN".equals(role) ? null : branchId;
        checkMayManage(user, role, branch);
        if (BRANCH_ROLES.contains(role) && (branch == null || !branches.names().containsKey(branch))) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "Choose the branch this person works at.");
        }
        UUID person = accounts.findOrInvite(email, fullName, phone, hospitalName(user));
        if (assignments.existsByUserIdAndRoleCodeAndOrganizationIdAndBranchId(
                person, role, user.organizationId(), branch)) {
            throw new BusinessException(ErrorCode.ALREADY_EXISTS, "This person already has this role here.");
        }
        RoleAssignment saved = assignments.saveAndFlush(
                new RoleAssignment(person, role, user.organizationId(), branch, canSetUrgency));
        audit.record(user.userId(), "STAFF_ADDED_" + role, "USER", person);
        return new StaffMember(saved, users.findById(person).orElseThrow(), branchName(saved, branches.names()));
    }

    @Transactional
    public StaffMember setUrgencyRight(CurrentUser user, UUID assignmentId, boolean allowed) {
        RoleAssignment assignment = manageable(user, assignmentId);
        assignment.allowUrgency(allowed);
        audit.record(user.userId(), allowed ? "URGENCY_RIGHT_GIVEN" : "URGENCY_RIGHT_REMOVED", "USER",
                assignment.getUserId());
        return new StaffMember(assignment, users.findById(assignment.getUserId()).orElseThrow(),
                branchName(assignment, branches.names()));
    }

    /** Takes effect on the person's next request, because roles are read each time. */
    @Transactional
    public void remove(CurrentUser user, UUID assignmentId) {
        RoleAssignment assignment = manageable(user, assignmentId);
        if (assignment.getUserId().equals(user.userId())) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "You cannot remove your own role.");
        }
        if ("DOCTOR".equals(assignment.getRoleCode())) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "Deactivate doctors on the Doctors page.");
        }
        assignments.delete(assignment);
        audit.record(user.userId(), "STAFF_REMOVED_" + assignment.getRoleCode(), "USER", assignment.getUserId());
    }

    @Transactional
    public void inviteAgain(CurrentUser user, UUID assignmentId) {
        AppUser person = users.findById(manageable(user, assignmentId).getUserId()).orElseThrow();
        accounts.sendInvitation(person, hospitalName(user));
        audit.record(user.userId(), "STAFF_INVITED_AGAIN", "USER", person.getId());
    }

    private RoleAssignment manageable(CurrentUser user, UUID assignmentId) {
        RoleAssignment assignment = assignments.findByIdAndOrganizationId(assignmentId, user.organizationId())
                .filter(a -> STAFF.contains(a.getRoleCode()))
                .filter(a -> user.branchId() == null || user.branchId().equals(a.getBranchId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        checkMayManage(user, assignment.getRoleCode(), assignment.getBranchId());
        return assignment;
    }

    /** A branch manager looks after the receptionists of their own branch, and nobody above that. */
    private static void checkMayManage(CurrentUser user, String role, UUID branchId) {
        boolean allowed = user.branchId() == null
                || ("RECEPTIONIST".equals(role) && user.branchId().equals(branchId));
        if (!allowed) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
    }

    private String hospitalName(CurrentUser user) {
        return organizations.activeNames(Set.of(user.organizationId())).get(user.organizationId());
    }

    private static String branchName(RoleAssignment assignment, Map<UUID, String> names) {
        return assignment.getBranchId() == null ? null : names.get(assignment.getBranchId());
    }
}
