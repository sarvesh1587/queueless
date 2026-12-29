package com.queueless.queue.domain;

import java.util.UUID;

import com.queueless.shared.persistence.EditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import org.hibernate.annotations.TenantId;

/** A room or desk, and the doctor who sits there now. Patients are sent to its name. */
@Entity
public class ServiceCounter extends EditableEntity {

    @TenantId
    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(updatable = false)
    private UUID branchId;

    private String name;

    private UUID currentDoctorId;

    private boolean active = true;

    protected ServiceCounter() {
    }

    public ServiceCounter(UUID branchId, String name, UUID currentDoctorId) {
        this.branchId = branchId;
        edit(name, currentDoctorId, true);
    }

    public final void edit(String name, UUID currentDoctorId, boolean active) {
        this.name = name.strip();
        this.currentDoctorId = currentDoctorId;
        this.active = active;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public String getName() {
        return name;
    }

    public UUID getCurrentDoctorId() {
        return currentDoctorId;
    }

    public boolean isActive() {
        return active;
    }
}
