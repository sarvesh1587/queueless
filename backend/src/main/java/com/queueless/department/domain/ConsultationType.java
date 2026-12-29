package com.queueless.department.domain;

import java.util.UUID;

import com.queueless.shared.persistence.EditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import org.hibernate.annotations.TenantId;

/** A kind of visit, such as "New patient", with the time planned for it. */
@Entity
public class ConsultationType extends EditableEntity {

    @TenantId
    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(updatable = false)
    private UUID departmentId;

    private String name;

    private int durationMinutes;

    private boolean active;

    protected ConsultationType() {
    }

    public ConsultationType(UUID departmentId, String name, int durationMinutes) {
        this.departmentId = departmentId;
        edit(name, durationMinutes, true);
    }

    public final void edit(String name, int durationMinutes, boolean active) {
        this.name = name.strip();
        this.durationMinutes = durationMinutes;
        this.active = active;
    }

    public UUID getDepartmentId() {
        return departmentId;
    }

    public String getName() {
        return name;
    }

    public int getDurationMinutes() {
        return durationMinutes;
    }

    public boolean isActive() {
        return active;
    }
}
