package com.queueless.shared.messaging;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.SmartLifecycle;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Publishes saved events. It runs right after a commit and once a second to pick up what an earlier attempt or a
 * stopped instance left behind. Locked rows are skipped, so several instances share the work.
 *
 * <p>An event is marked as published only after the broker confirmed it. If the application stops between the two,
 * the event is sent again; consumers recognise it by its ID.
 */
@Component
class OutboxRelay implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final int BATCH = 100;

    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;
    private final RabbitTemplate rabbit;
    private final JsonMapper json;
    private final Semaphore work = new Semaphore(0);
    private volatile boolean running;
    private Thread thread;

    OutboxRelay(JdbcClient jdbc, TransactionTemplate transaction, RabbitTemplate rabbit, JsonMapper json) {
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.rabbit = rabbit;
        this.json = json;
    }

    void wake() {
        work.release();
    }

    @Override
    public void start() {
        running = true;
        thread = Thread.ofPlatform().name("outbox-relay").start(this::run);
    }

    @Override
    public void stop() {
        running = false;
        wake();
        try {
            thread.join(10_000);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private void run() {
        boolean reachable = true;
        while (running) {
            try {
                work.tryAcquire(1, TimeUnit.SECONDS);
                work.drainPermits();
                int published;
                do {
                    published = transaction.execute(status -> publishBatch());
                } while (published == BATCH && running);
                if (!reachable) {
                    log.info("Events are being published again");
                    reachable = true;
                }
            } catch (InterruptedException ex) {
                return;
            } catch (RuntimeException ex) {
                // Nothing is lost: the events stay in the table. One line per outage is enough.
                if (reachable) {
                    log.warn("Events cannot be published right now and will be retried: {}", ex.toString());
                    reachable = false;
                }
            }
        }
    }

    private record Row(UUID id, String type, UUID organizationId, String payload, Instant createdAt,
                       String traceparent) {
    }

    private int publishBatch() {
        List<Row> rows = jdbc.sql("""
                SELECT id, type, organization_id, payload::text AS payload, created_at, traceparent FROM outbox_event
                WHERE published_at IS NULL ORDER BY id LIMIT ? FOR UPDATE SKIP LOCKED
                """).param(BATCH).query((rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getString("type"),
                rs.getObject("organization_id", UUID.class), rs.getString("payload"),
                rs.getTimestamp("created_at").toInstant(), rs.getString("traceparent"))).list();
        List<CorrelationData> confirms = new ArrayList<>();
        for (Row row : rows) {
            Event event = new Event(row.id(), row.type(), row.organizationId(), row.createdAt(),
                    json.readTree(row.payload()));
            confirms.add(publish(row, json.writeValueAsString(event)));
        }
        for (CorrelationData confirm : confirms) {
            await(confirm);
        }
        if (!rows.isEmpty()) {
            jdbc.sql("UPDATE outbox_event SET published_at = now() WHERE id = ANY (?)")
                    .param(rows.stream().map(Row::id).toArray(UUID[]::new)).update();
        }
        return rows.size();
    }

    private CorrelationData publish(Row row, String body) {
        Message message = MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
                .setContentType("application/json").setMessageId(row.id().toString())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT).build();
        if (row.traceparent() != null) {
            message.getMessageProperties().setHeader(TraceContexts.HEADER, row.traceparent());
        }
        CorrelationData confirm = new CorrelationData(row.id().toString());
        rabbit.send(EventTopology.EXCHANGE, row.type(), message, confirm);
        return confirm;
    }

    static void await(CorrelationData confirm) {
        try {
            if (!confirm.getFuture().get(5, TimeUnit.SECONDS).ack()) {
                throw new IllegalStateException("The broker refused an event");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted", ex);
        } catch (ExecutionException | TimeoutException ex) {
            throw new IllegalStateException("The broker did not confirm an event", ex);
        }
    }
}
