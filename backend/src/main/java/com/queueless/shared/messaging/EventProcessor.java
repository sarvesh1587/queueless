package com.queueless.shared.messaging;

import java.time.Duration;
import java.util.List;

import com.queueless.shared.tenancy.TenantContext;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Runs a consumer for one message: once per event, in the right hospital, with retries. */
@Component
class EventProcessor {

    static final String ATTEMPT = "x-attempt";
    static final String ERROR = "x-error";
    private static final Logger log = LoggerFactory.getLogger(EventProcessor.class);

    private final JsonMapper json;
    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;
    private final RabbitTemplate rabbit;
    private final List<Duration> delays;
    private final MeterRegistry meters;

    EventProcessor(JsonMapper json, JdbcClient jdbc, TransactionTemplate transaction, RabbitTemplate rabbit,
                   MessagingProperties properties, MeterRegistry meters) {
        this.json = json;
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.rabbit = rabbit;
        this.meters = meters;
        this.delays = properties.retryDelays();
    }

    void process(EventConsumer consumer, Message message) {
        int attempt = message.getMessageProperties().getHeader(ATTEMPT) instanceof Number n ? n.intValue() : 0;
        try {
            Event event = json.readValue(message.getBody(), Event.class);
            TenantContext.callAs(event.organizationId(), () -> {
                if (consumer.everyInstance()) {
                    consumer.handle(event, true);
                } else {
                    transaction.executeWithoutResult(status -> once(consumer, event, attempt >= delays.size()));
                }
                return null;
            });
            count(consumer, "handled");
        } catch (RuntimeException ex) {
            log.warn("Consumer {} failed on message {}, attempt {}: {}", consumer.name(),
                    message.getMessageProperties().getMessageId(), attempt + 1, ex.getClass().getSimpleName());
            count(consumer, consumer.everyInstance() || attempt >= delays.size() ? "gave_up" : "failed");
            if (!consumer.everyInstance()) {
                putAside(consumer, message, attempt, ex);
            }
        }
    }

    private void count(EventConsumer consumer, String outcome) {
        meters.counter("queueless.events", "consumer", consumer.name(), "outcome", outcome).increment();
    }

    /** The mark and the consumer's work are saved together, so neither exists without the other. */
    private void once(EventConsumer consumer, Event event, boolean lastAttempt) {
        int marked = jdbc.sql("INSERT INTO processed_message (consumer, event_id) VALUES (?, ?) ON CONFLICT DO NOTHING")
                .params(consumer.name(), event.id()).update();
        if (marked == 1) {
            consumer.handle(event, lastAttempt);
        }
    }

    /** If this fails too, the exception makes the broker deliver the original again. */
    private void putAside(EventConsumer consumer, Message message, int attempt, RuntimeException error) {
        boolean again = attempt < delays.size();
        String target = again ? EventTopology.retryQueue(consumer, delays.get(attempt))
                : EventTopology.deadQueue(consumer.name());
        message.getMessageProperties().setHeader(ATTEMPT, attempt + 1);
        // Only the type: a message text can quote personal data.
        message.getMessageProperties().setHeader(ERROR, error.getClass().getSimpleName());
        CorrelationData confirm = new CorrelationData();
        rabbit.send("", target, message, confirm);
        OutboxRelay.await(confirm);
        if (!again) {
            log.error("Consumer {} gave up on message {}. It is kept in {}.", consumer.name(),
                    message.getMessageProperties().getMessageId(), target);
        }
    }
}
