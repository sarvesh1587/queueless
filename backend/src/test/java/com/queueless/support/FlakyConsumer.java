package com.queueless.support;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.queueless.shared.messaging.Event;
import com.queueless.shared.messaging.EventConsumer;

/** Fails as often as a test asks for. */
public class FlakyConsumer implements EventConsumer {

    public static final String TYPE = "test.flaky";
    public volatile int failuresLeft;
    public final List<UUID> handled = new CopyOnWriteArrayList<>();

    @Override
    public String name() {
        return "flaky";
    }

    @Override
    public Set<String> types() {
        return Set.of(TYPE);
    }

    @Override
    public void handle(Event event, boolean lastAttempt) {
        if (failuresLeft > 0) {
            failuresLeft--;
            throw new IllegalStateException("Told to fail");
        }
        handled.add(event.id());
    }
}
