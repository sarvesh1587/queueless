package com.queueless.shared.security;

import java.util.Set;
import java.util.UUID;

/**
 * The signed-in person and the role they are acting in. A new patient has no hospital yet,
 * so everything after {@code sessionId} can be empty.
 */
public record CurrentUser(
        UUID userId,
        UUID sessionId,
        UUID assignmentId,
        String role,
        UUID organizationId,
        UUID branchId,
        Set<String> permissions) {

    public boolean may(String permission) {
        return permissions.contains(permission);
    }

    /** Whether the role covers a branch. Hospital-wide roles have none of their own and cover all. */
    public boolean coversBranch(UUID branch) {
        return branchId == null || branchId.equals(branch);
    }
}
