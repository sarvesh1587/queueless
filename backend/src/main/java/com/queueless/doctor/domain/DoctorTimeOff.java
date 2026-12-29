package com.queueless.doctor.domain;

import java.time.Instant;
import java.util.UUID;

import com.queueless.shared.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import org.hibernate.annotations.TenantId;

@Entity
public class DoctorTimeOff extends BaseEntity {

    @TenantId
    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    private UUID doctorId;

    private Instant startsAt;

    private Instant endsAt;

    private String reason;

    protected DoctorTimeOff() {
    }

    public DoctorTimeOff(UUID doctorId, Instant startsAt, Instant endsAt, String reason) {
        this.doctorId = doctorId;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.reason = reason == null || reason.isBlank() ? null : reason.strip();
    }

    public Instant getStartsAt() {
        return startsAt;
    }

    public Instant getEndsAt() {
        return endsAt;
    }

    public String getReason() {
        return reason;
    }
}
