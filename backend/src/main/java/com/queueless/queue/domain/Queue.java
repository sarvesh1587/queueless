package com.queueless.queue.domain;

import java.util.UUID;

import com.queueless.shared.persistence.EditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import org.hibernate.annotations.TenantId;

@Entity
public class Queue extends EditableEntity {

    @TenantId
    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(updatable = false)
    private UUID branchId;

    @Column(updatable = false)
    private UUID departmentId;

    @Column(updatable = false)
    private UUID doctorId;

    private String name;

    @Column(updatable = false)
    private String code;

    private boolean allowsRemoteJoin;

    private boolean active;

    protected Queue() {
    }

    public Queue(UUID branchId, UUID departmentId, UUID doctorId, String name, String code, boolean allowsRemoteJoin) {
        this.branchId = branchId;
        this.departmentId = departmentId;
        this.doctorId = doctorId;
        this.code = code;
        edit(name, allowsRemoteJoin, true);
    }

    public final void edit(String name, boolean allowsRemoteJoin, boolean active) {
        this.name = name.strip();
        this.allowsRemoteJoin = allowsRemoteJoin;
        this.active = active;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public UUID getDepartmentId() {
        return departmentId;
    }

    /** Empty for a pooled queue, which any doctor of the department serves. */
    public UUID getDoctorId() {
        return doctorId;
    }

    public String getName() {
        return name;
    }

    public String getCode() {
        return code;
    }

    public boolean allowsRemoteJoin() {
        return allowsRemoteJoin;
    }

    public boolean isActive() {
        return active;
    }
}
