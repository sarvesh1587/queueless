package com.queueless.shared.security;

import java.util.Optional;
import java.util.UUID;

/** Implemented by the auth module, which owns the session tables. */
public interface SessionDirectory {

    /** The session as it stands now, or empty once it is revoked, expired or its account is disabled. */
    Optional<CurrentUser> findLive(UUID sessionId, UUID userId);
}
