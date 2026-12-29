package com.queueless.queue.api;

import java.util.UUID;

/** Raised in the transaction that ends the token of a booked visit. */
public record VisitEnded(UUID appointmentId, Outcome outcome) {

    public enum Outcome { COMPLETED, CANCELLED, NO_SHOW }
}
