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
}
