package com.queueless.shared.messaging;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * How far publishing is behind. A growing age is the first sign of a broken broker. Every instance reports the same
 * table, so take the maximum over the instances, not the sum.
 */
@Component
class OutboxMetrics implements MeterBinder {

    private final JdbcClient jdbc;

    OutboxMetrics(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder("queueless.outbox.waiting", () -> read("count(*)"))
                .description("Events saved but not yet published").register(registry);
        Gauge.builder("queueless.outbox.oldest", () -> read("coalesce(extract(epoch FROM now() - min(created_at)), 0)"))
                .description("Age of the oldest event not yet published").baseUnit("seconds").register(registry);
    }

    private double read(String value) {
        return jdbc.sql("SELECT " + value + " FROM outbox_event WHERE published_at IS NULL")
                .query(Double.class).single();
    }
}
