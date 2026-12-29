package com.queueless.auth.application;

import java.util.UUID;

public record RoleContext(
        UUID assignmentId, String role, UUID organizationId, String organizationName, UUID branchId, String branchName) {
}
