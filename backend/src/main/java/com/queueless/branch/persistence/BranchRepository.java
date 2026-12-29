package com.queueless.branch.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.queueless.branch.domain.Branch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface BranchRepository extends JpaRepository<Branch, UUID> {

    List<Branch> findAllByOrderByName();

    /** A query on purpose: Hibernate adds the tenant to queries, which a plain load by key would not guarantee. */
    @Query("select b from Branch b where b.id = :id")
    Optional<Branch> findInTenant(UUID id);
}
