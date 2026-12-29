package com.queueless.auth.api;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** What other modules may ask of the identity tables, which only the auth module reads. */
public interface Accounts {

    record Person(UUID id, String fullName, String email, String phone) {

        @Override
        public String toString() {
            return "Person[" + id + "]";
        }
    }

    /** The account with this email, or a new one whose owner is emailed a link to choose a password. */
    UUID findOrInvite(String email, String fullName, String phone, String hospitalName);

    /** Does nothing when the person already has the role there. */
    void grant(UUID userId, String role, UUID organizationId, UUID branchId);

    void revoke(UUID userId, String role, UUID organizationId);

    Map<UUID, Person> people(Collection<UUID> userIds);
}
