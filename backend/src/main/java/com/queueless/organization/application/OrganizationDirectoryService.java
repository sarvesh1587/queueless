package com.queueless.organization.application;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

    @Override
    @Transactional(readOnly = true)
    public List<UUID> activeIds() {
        return organizations.findByStatusOrderByName(Organization.Status.ACTIVE).stream()
                .map(Organization::getId).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrganizationInfo> active() {
        return organizations.findByStatusOrderByName(Organization.Status.ACTIVE).stream()
                .map(OrganizationDirectoryService::info).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<OrganizationInfo> activeBySlug(String slug) {
        return organizations.findBySlugAndStatus(slug, Organization.Status.ACTIVE).map(OrganizationDirectoryService::info);
    }

    private static OrganizationInfo info(Organization organization) {
        return new OrganizationInfo(organization.getId(), organization.getName(), organization.getSlug());
    }
}
