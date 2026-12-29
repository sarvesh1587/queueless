package com.queueless.auth.persistence;

import java.util.List;
import java.util.UUID;

import com.queueless.auth.domain.RoleAssignment;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleAssignmentRepository extends JpaRepository<RoleAssignment, UUID> {

    List<RoleAssignment> findByUserIdOrderByCreatedAtAscIdAsc(UUID userId);

    boolean existsByRoleCode(String roleCode);
}
