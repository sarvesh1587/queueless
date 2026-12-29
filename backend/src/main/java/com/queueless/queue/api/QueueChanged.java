package com.queueless.queue.api;

import java.util.UUID;

/** Raised in the transaction of every change to a queue. Carries identifiers only: listeners read what they need. */
public record QueueChanged(UUID queueId, UUID branchId, long revision) {
}
