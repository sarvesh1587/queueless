package com.queueless.organization.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface OrganizationDirectory {

    record OrganizationInfo(UUID id, String name, String slug) {
    }

    /** Active hospitals by name, for the public list. */
    List<OrganizationInfo> active();

    Optional<OrganizationInfo> activeBySlug(String slug);

    /** Names of those organizations that are active. Pending and suspended ones are left out. */
    Map<UUID, String> activeNames(Collection<UUID> ids);

    /** Every active organization, for background jobs that work hospital by hospital. */
    List<UUID> activeIds();
}
