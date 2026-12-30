package com.queueless.shared.messaging;

import com.queueless.shared.tenancy.TenantContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * Saves an event in the transaction that causes it, so an event exists exactly when its change does.
 * {@link OutboxRelay} publishes it afterwards, also when the broker was down at the time.
 */
@Component
public class Outbox {

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final OutboxRelay relay;
    private final TraceContexts traces;

    Outbox(JdbcClient jdbc, JsonMapper json, OutboxRelay relay, TraceContexts traces) {
        this.jdbc = jdbc;
        this.json = json;
        this.relay = relay;
        this.traces = traces;
    }

    /** The payload must not hold a patient's name or contact details. */
    public void add(String type, Object payload) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("An event needs the transaction of the change it reports");
        }
        jdbc.sql("INSERT INTO outbox_event (organization_id, type, payload, traceparent) VALUES (?, ?, ?::jsonb, ?)")
                .params(TenantContext.get(), type, json.writeValueAsString(payload), traces.current()).update();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                relay.wake();
            }
        });
    }
}
