package com.queueless.auth.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What other modules may ask of the identity tables, which only the auth module reads. */
public interface Accounts {

    record Person(UUID id, String fullName, String email, String phone, boolean emailVerified) {

        /** Where messages may go. Empty until the person has shown that the address is theirs. */
        public String reachableEmail() {
            return emailVerified ? email : null;
        }

        @Override
        public String toString() {
            return "Person[" + id + "]";
        }
    }

    /**
     * The account with this email, or a new one whose owner is emailed a link to choose a password. An account whose
     * email nobody confirmed is handed over in the same way, because a stranger may have opened it in advance.
     */
    UUID findOrInvite(String email, String fullName, String phone, String hospitalName);

    /** Does nothing when the person already has the role there. */
    void grant(UUID userId, String role, UUID organizationId, UUID branchId);

    void revoke(UUID userId, String role, UUID organizationId);

    /** Everyone who holds one of these roles for the branch or for the whole hospital. */
    List<UUID> holders(UUID organizationId, UUID branchId, Collection<String> roles);

    Map<UUID, Person> people(Collection<UUID> userIds);
}
