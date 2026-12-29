package com.queueless.audit.api;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Implemented by the auth module, which owns the accounts. */
public interface ActorNames {

    Map<UUID, String> namesOf(Collection<UUID> userIds);
}
