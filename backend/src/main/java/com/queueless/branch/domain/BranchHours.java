package com.queueless.branch.domain;

import java.time.LocalTime;
import java.util.UUID;

import com.queueless.shared.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import org.hibernate.annotations.TenantId;

@Entity
public class BranchHours extends BaseEntity {

    @TenantId
    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    private UUID branchId;

    private int weekday;

    private LocalTime opens;

    private LocalTime closes;

    protected BranchHours() {
    }

    public BranchHours(UUID branchId, int weekday, LocalTime opens, LocalTime closes) {
        this.branchId = branchId;
        this.weekday = weekday;
        this.opens = opens;
        this.closes = closes;
    }

    public int getWeekday() {
        return weekday;
    }

    public LocalTime getOpens() {
        return opens;
    }

    public LocalTime getCloses() {
        return closes;
    }
}
