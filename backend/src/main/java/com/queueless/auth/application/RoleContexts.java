package com.queueless.auth.application;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import com.queueless.auth.domain.RoleAssignment;
import com.queueless.auth.persistence.RoleAssignmentRepository;
import com.queueless.branch.api.BranchDirectory;
import com.queueless.organization.api.OrganizationDirectory;
import com.queueless.shared.tenancy.TenantContext;
import org.springframework.stereotype.Component;

/** The roles a person can act in right now, oldest first. Roles in inactive hospitals are left out. */
@Component
class RoleContexts {

    private final RoleAssignmentRepository assignments;
    private final OrganizationDirectory organizations;
    private final BranchDirectory branches;

    RoleContexts(RoleAssignmentRepository assignments, OrganizationDirectory organizations, BranchDirectory branches) {
        this.assignments = assignments;
        this.organizations = organizations;
        this.branches = branches;
    }

    /** Must be called outside a transaction: branch names are read hospital by hospital, each as its own tenant. */
    List<RoleContext> of(UUID userId) {
        List<RoleAssignment> held = assignments.findByUserIdOrderByCreatedAtAscIdAsc(userId);
        Map<UUID, String> organizationNames = organizations.activeNames(held.stream()
                .map(RoleAssignment::getOrganizationId).filter(Objects::nonNull).collect(Collectors.toSet()));
        return held.stream()
                .filter(a -> a.getOrganizationId() == null || organizationNames.containsKey(a.getOrganizationId()))
                .map(a -> new RoleContext(a.getId(), a.getRoleCode(), a.getOrganizationId(),
                        a.getOrganizationId() == null ? null : organizationNames.get(a.getOrganizationId()),
                        a.getBranchId(), branchName(a)))
                .toList();
    }

    private String branchName(RoleAssignment assignment) {
        if (assignment.getBranchId() == null) {
            return null;
        }
        return TenantContext.callAs(assignment.getOrganizationId(), branches::names).get(assignment.getBranchId());
    }
}
