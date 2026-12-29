package com.queueless.doctor.api;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DoctorDirectory {

    record DoctorInfo(UUID id, UUID userId, UUID departmentId, UUID branchId, String name, boolean active) {
    }

    /** Time a doctor is really there: the weekly schedule within opening hours, without holidays and time off. */
    record WorkingPeriod(Instant start, Instant end, int walkInShare) {
    }

    List<DoctorInfo> all();

    Optional<DoctorInfo> find(UUID doctorId);

    Optional<DoctorInfo> ofUser(UUID userId);

    /** In time order. Dates are calendar days at the doctor's branch, both included. */
    List<WorkingPeriod> workingPeriods(UUID doctorId, LocalDate from, LocalDate to);
}
