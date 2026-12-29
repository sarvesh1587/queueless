package com.queueless.doctor.domain;

import java.util.UUID;

import com.queueless.shared.persistence.EditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import org.hibernate.annotations.TenantId;

@Entity
public class Doctor extends EditableEntity {

    @TenantId
    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(updatable = false)
    private UUID userId;

    private UUID departmentId;

    private String displayName;

    private String registrationNo;

    private boolean active;

    protected Doctor() {
    }

    public Doctor(UUID userId, UUID departmentId, String displayName, String registrationNo) {
        this.userId = userId;
        edit(departmentId, displayName, registrationNo, true);
    }

    public final void edit(UUID departmentId, String displayName, String registrationNo, boolean active) {
        this.departmentId = departmentId;
        this.displayName = displayName.strip();
        this.registrationNo = registrationNo == null || registrationNo.isBlank() ? null : registrationNo.strip();
        this.active = active;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getDepartmentId() {
        return departmentId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getRegistrationNo() {
        return registrationNo;
    }

    public boolean isActive() {
        return active;
    }
}
