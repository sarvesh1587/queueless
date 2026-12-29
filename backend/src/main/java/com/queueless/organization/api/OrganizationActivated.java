package com.queueless.organization.api;

import java.util.UUID;

/** Raised inside the activating transaction, so a hospital never goes live without its first administrator. */
public record OrganizationActivated(UUID organizationId, String name, String contactName, String contactEmail,
                                    String contactPhone) {

    @Override
    public String toString() {
        return "OrganizationActivated[" + organizationId + "]";
    }
}
