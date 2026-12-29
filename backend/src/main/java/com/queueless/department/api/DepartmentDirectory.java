package com.queueless.department.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DepartmentDirectory {

    record DepartmentInfo(UUID id, UUID branchId, String name, String code, int noShowAfterMinutes, boolean active) {
    }

    record VisitType(UUID id, UUID departmentId, String name, int durationMinutes, boolean active) {
    }

    List<DepartmentInfo> all();

    Optional<DepartmentInfo> find(UUID departmentId);

    List<VisitType> visitTypes();

    Optional<VisitType> visitType(UUID id);
}
