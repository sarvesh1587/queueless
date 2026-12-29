package com.queueless.organization.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.queueless.organization.domain.Organization;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrganizationRepository extends JpaRepository<Organization, UUID> {

    List<Organization> findByIdInAndStatus(Collection<UUID> ids, Organization.Status status);

    List<Organization> findByStatusOrderByName(Organization.Status status);

    Optional<Organization> findBySlugAndStatus(String slug, Organization.Status status);

    boolean existsBySlug(String slug);

    Page<Organization> findByStatusIn(Collection<Organization.Status> statuses, Pageable page);
}
