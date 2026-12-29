package com.queueless.queue.api;

import java.util.UUID;

import com.queueless.shared.security.CurrentUser;

/** Who may be told that a queue has changed. */
public interface QueueWatch {

    /** Staff who can see the queue, and patients who have a token in it today. */
    boolean mayWatchQueue(CurrentUser user, UUID queueId);

    boolean mayWatchBranch(CurrentUser user, UUID branchId);

    /** Whether this is the key of a working screen of the branch. */
    boolean isDisplayOf(String displayKey, UUID branchId);
}
