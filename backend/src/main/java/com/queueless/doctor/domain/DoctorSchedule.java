package com.queueless.doctor.domain;

import java.time.LocalTime;
import java.util.UUID;

import com.queueless.shared.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import org.hibernate.annotations.TenantId;

/** One working period of a weekday, in the branch's time zone. */
@Entity
public class DoctorSchedule extends BaseEntity {

    @TenantId
    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    private UUID doctorId;

    private int weekday;

    private LocalTime starts;

    private LocalTime ends;

    private int walkInShare;

    protected DoctorSchedule() {
    }

    public DoctorSchedule(UUID doctorId, int weekday, LocalTime starts, LocalTime ends, int walkInShare) {
        this.doctorId = doctorId;
        this.weekday = weekday;
        this.starts = starts;
        this.ends = ends;
        this.walkInShare = walkInShare;
    }

    public int getWeekday() {
        return weekday;
    }

    public LocalTime getStarts() {
        return starts;
    }

    public LocalTime getEnds() {
        return ends;
    }

    public int getWalkInShare() {
        return walkInShare;
    }
}
