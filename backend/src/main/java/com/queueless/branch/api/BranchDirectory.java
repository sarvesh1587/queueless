package com.queueless.branch.api;

import java.util.Map;
import java.util.UUID;

public interface BranchDirectory {

    /** Branch names of the active tenant. */
    Map<UUID, String> names();
}
