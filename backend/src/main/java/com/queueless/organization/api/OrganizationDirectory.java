package com.queueless.organization.api;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

public interface OrganizationDirectory {

    /** Names of those organizations that are active. Pending and suspended ones are left out. */
    Map<UUID, String> activeNames(Collection<UUID> ids);
}
