package com.queueless.queue.api;

import java.util.UUID;

/** Payload of the event {@value #TYPE}. It carries identifiers only: listeners read what they need. */
public record QueueChanged(UUID queueId, UUID branchId, long revision) {

    public static final String TYPE = "queue.changed";
}
