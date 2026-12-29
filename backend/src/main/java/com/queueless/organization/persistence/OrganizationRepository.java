package com.queueless.organization.persistence;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.queueless.organization.domain.Organization;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrganizationRepository extends JpaRepository<Organization, UUID> {

    List<Organization> findByIdInAndStatus(Collection<UUID> ids, Organization.Status status);
}
