package com.queueless.branch.api;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface BranchDirectory {

    record BranchInfo(UUID id, String name, String code, ZoneId zone, String address, boolean active) {
    }

    record Opening(LocalTime opens, LocalTime closes) {
    }

    /** Branch names of the active tenant. */
    Map<UUID, String> names();

    List<BranchInfo> all();

    Optional<BranchInfo> find(UUID branchId);

    /** Opening hours on each date of a range. Closed days and holidays are left out. */
    Map<LocalDate, Opening> openings(UUID branchId, LocalDate from, LocalDate to);
}
