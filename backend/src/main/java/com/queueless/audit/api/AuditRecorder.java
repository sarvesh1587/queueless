package com.queueless.audit.api;

import java.util.UUID;

public interface AuditRecorder {

    /**
     * Adds an entry for the active tenant, or a platform entry when there is none.
     * Must be called inside the transaction that makes the change, so both are kept or neither.
     */
    void record(UUID actorId, String action, String entityType, UUID entityId);
}
