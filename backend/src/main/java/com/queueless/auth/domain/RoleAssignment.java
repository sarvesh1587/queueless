package com.queueless.auth.domain;

import java.util.UUID;

import com.queueless.shared.persistence.BaseEntity;
import jakarta.persistence.Entity;

/** One role a person holds. The organization is empty only for the super admin; the branch means "this branch only". */
@Entity
public class RoleAssignment extends BaseEntity {

    public static final String SUPER_ADMIN = "SUPER_ADMIN";

    private UUID userId;

    private String roleCode;

    private UUID organizationId;

    private UUID branchId;

    private boolean canSetUrgency;

    protected RoleAssignment() {
    }

    public RoleAssignment(UUID userId, String roleCode, UUID organizationId, UUID branchId, boolean canSetUrgency) {
        this.userId = userId;
        this.roleCode = roleCode;
        this.organizationId = organizationId;
        this.branchId = branchId;
        this.canSetUrgency = canSetUrgency;
    }

    public void allowUrgency(boolean allowed) {
        this.canSetUrgency = allowed;
    }

    public boolean canSetUrgency() {
        return canSetUrgency;
    }

    public static RoleAssignment superAdmin(UUID userId) {
        RoleAssignment assignment = new RoleAssignment();
        assignment.userId = userId;
        assignment.roleCode = SUPER_ADMIN;
        return assignment;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getRoleCode() {
        return roleCode;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public UUID getBranchId() {
        return branchId;
    }
}
