package com.queueless.scheduling.api;

import java.time.Instant;
import java.util.UUID;

/**
 * What ranking needs to know about one person in line.
 *
 * @param order       position of arrival, which settles equal scores
 * @param booked      has an appointment and arrived for it on time
 * @param returning   is back from a test ordered in the same visit
 * @param waitingFrom when their waiting time began; for a booked patient never before the booked time
 */
public record WaitingToken(UUID id, int order, Urgency urgency, boolean booked, boolean returning, Instant waitingFrom) {

    /** Nobody with a bonus: the people the fairness rule protects. */
    boolean isPlain() {
        return urgency == Urgency.ROUTINE && !booked;
    }
}
