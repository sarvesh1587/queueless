package com.queueless.branch.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.queueless.branch.domain.BranchHoliday;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface BranchHolidayRepository extends JpaRepository<BranchHoliday, UUID> {

    List<BranchHoliday> findByBranchIdAndHolidayDateGreaterThanEqualOrderByHolidayDate(UUID branchId, LocalDate from);

    @Query("select h from BranchHoliday h where h.id = :id and h.branchId = :branchId")
    Optional<BranchHoliday> findInBranch(UUID id, UUID branchId);
}
