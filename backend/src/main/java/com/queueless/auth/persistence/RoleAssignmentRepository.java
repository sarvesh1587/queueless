package com.queueless.auth.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.queueless.auth.domain.RoleAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface RoleAssignmentRepository extends JpaRepository<RoleAssignment, UUID> {

    List<RoleAssignment> findByUserIdOrderByCreatedAtAscIdAsc(UUID userId);

    boolean existsByRoleCode(String roleCode);

    /** This table has no row-level security, so every query about a hospital must name it. */
    List<RoleAssignment> findByOrganizationIdAndRoleCodeInOrderByCreatedAt(UUID organizationId, Collection<String> roles);

    Optional<RoleAssignment> findByIdAndOrganizationId(UUID id, UUID organizationId);

    boolean existsByUserIdAndRoleCodeAndOrganizationIdAndBranchId(
            UUID userId, String roleCode, UUID organizationId, UUID branchId);

    @Modifying
    @Query("""
            delete from RoleAssignment a
            where a.userId = :userId and a.roleCode = :role and a.organizationId = :organizationId
            """)
    int remove(UUID userId, String role, UUID organizationId);
}
