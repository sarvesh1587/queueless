package com.queueless.department.domain;

import java.util.UUID;

import com.queueless.shared.persistence.EditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import org.hibernate.annotations.TenantId;

@Entity
public class Department extends EditableEntity {

    @TenantId
    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(updatable = false)
    private UUID branchId;

    private String name;

    @Column(updatable = false)
    private String code;

    private int noShowAfterMinutes;

    private boolean active;

    protected Department() {
    }

    public Department(UUID branchId, String name, String code, int noShowAfterMinutes) {
        this.branchId = branchId;
        this.code = code;
        edit(name, noShowAfterMinutes, true);
    }

    public final void edit(String name, int noShowAfterMinutes, boolean active) {
        this.name = name.strip();
        this.noShowAfterMinutes = noShowAfterMinutes;
        this.active = active;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public String getName() {
        return name;
    }

    public String getCode() {
        return code;
    }

    public int getNoShowAfterMinutes() {
        return noShowAfterMinutes;
    }

    public boolean isActive() {
        return active;
    }
}
