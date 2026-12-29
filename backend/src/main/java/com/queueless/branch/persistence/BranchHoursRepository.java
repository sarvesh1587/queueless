package com.queueless.branch.persistence;

import java.util.List;
import java.util.UUID;

import com.queueless.branch.domain.BranchHours;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface BranchHoursRepository extends JpaRepository<BranchHours, UUID> {

    List<BranchHours> findByBranchIdOrderByWeekday(UUID branchId);

    @Modifying
    @Query("delete from BranchHours h where h.branchId = :branchId")
    void clear(UUID branchId);
}
