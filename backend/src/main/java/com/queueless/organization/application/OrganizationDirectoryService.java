package com.queueless.organization.application;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.queueless.organization.api.OrganizationDirectory;
import com.queueless.organization.domain.Organization;
import com.queueless.organization.persistence.OrganizationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class OrganizationDirectoryService implements OrganizationDirectory {

    private final OrganizationRepository organizations;

    OrganizationDirectoryService(OrganizationRepository organizations) {
        this.organizations = organizations;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, String> activeNames(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return organizations.findByIdInAndStatus(ids, Organization.Status.ACTIVE).stream()
                .collect(Collectors.toMap(Organization::getId, Organization::getName));
    }
}
