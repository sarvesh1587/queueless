package com.queueless.queue.domain;

import java.util.Map;
import java.util.Set;

/** The state machine of a token. Every change goes through {@link #canBecome}, so nothing outside this table happens. */
public enum TokenStatus {

    WAITING, CALLED, IN_SERVICE, ON_HOLD, SKIPPED, COMPLETED, CANCELLED, NO_SHOW;

    private static final Map<TokenStatus, Set<TokenStatus>> NEXT = Map.of(
            WAITING, Set.of(CALLED, ON_HOLD, CANCELLED),
            // CALLED again is a recall.
            CALLED, Set.of(CALLED, IN_SERVICE, SKIPPED, ON_HOLD, CANCELLED),
            // On hold from the room: the patient was sent for a test and will be back.
            IN_SERVICE, Set.of(COMPLETED, ON_HOLD),
            ON_HOLD, Set.of(WAITING, CANCELLED),
            SKIPPED, Set.of(CALLED, WAITING, NO_SHOW, CANCELLED));

    public boolean canBecome(TokenStatus next) {
        return NEXT.getOrDefault(this, Set.of()).contains(next);
    }

    public boolean isFinal() {
        return !NEXT.containsKey(this);
    }

    /** Only someone who is not being served can move to another queue. */
    public boolean canMoveQueue() {
        return this == WAITING || this == ON_HOLD || this == SKIPPED;
    }
}
