package com.queueless.shared.messaging;

import java.util.Set;

/**
 * Handles events of some types. Implement it as a bean and the queues are set up for it.
 *
 * <p>A durable consumer gets each event once, in a transaction for the event's hospital, even if the broker delivers
 * it twice. If it throws, the event is retried later and finally kept in a dead letter queue.
 */
public interface EventConsumer {

    /** Part of the queue's name, so it must never change. */
    String name();

    Set<String> types();

    void handle(Event event, boolean lastAttempt);

    /** True for a consumer that every running instance needs and that may miss events while it is down. */
    default boolean everyInstance() {
        return false;
    }
}
