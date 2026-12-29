package com.queueless.branch.domain;

import java.time.LocalDate;
import java.util.UUID;

import com.queueless.shared.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import org.hibernate.annotations.TenantId;

@Entity
public class BranchHoliday extends BaseEntity {

    @TenantId
    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    private UUID branchId;

    private LocalDate holidayDate;

    private String name;

    protected BranchHoliday() {
    }

    public BranchHoliday(UUID branchId, LocalDate holidayDate, String name) {
        this.branchId = branchId;
        this.holidayDate = holidayDate;
        this.name = name.strip();
    }

    public UUID getBranchId() {
        return branchId;
    }

    public LocalDate getHolidayDate() {
        return holidayDate;
    }

    public String getName() {
        return name;
    }
}
