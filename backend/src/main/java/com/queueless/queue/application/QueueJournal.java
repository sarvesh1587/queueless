package com.queueless.queue.application;

import java.time.Duration;
import java.util.UUID;

import com.queueless.queue.api.QueueChanged;
import com.queueless.queue.api.VisitEnded;
import com.queueless.queue.domain.Queue;
import com.queueless.queue.domain.QueueDay;
import com.queueless.queue.domain.QueueToken;
import com.queueless.queue.domain.TokenStatus;
import com.queueless.queue.persistence.QueueTokenRepository;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.Constraints;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.messaging.Outbox;
import com.queueless.shared.tenancy.TenantContext;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Saves a change together with its history entry, and tells the rest of the application. */
@Component
class QueueJournal {

    private final QueueTokenRepository tokens;
    private final JdbcClient jdbc;
    private final ApplicationEventPublisher events;
    private final Outbox outbox;
    private final MeterRegistry meters;

    QueueJournal(QueueTokenRepository tokens, JdbcClient jdbc, ApplicationEventPublisher events, Outbox outbox,
                 MeterRegistry meters) {
        this.tokens = tokens;
        this.jdbc = jdbc;
        this.events = events;
        this.outbox = outbox;
        this.meters = meters;
    }

    void record(QueueToken token, String type, TokenStatus from, UUID actorId, String reason) {
        save(token);
        jdbc.sql("""
                INSERT INTO queue_event (organization_id, token_id, type, from_status, to_status, actor_id, reason)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """).params(TenantContext.get(), token.getId(), type, from == null ? null : from.name(),
                token.getStatus().name(), actorId, reason == null || reason.isBlank() ? null : reason.strip()).update();
        if (type.equals("ISSUED") || type.equals("CALLED") && token.isFirstCall()) {
            measure(token, type);
        }
        if (token.getAppointmentId() != null && token.getStatus().isFinal()) {
            events.publishEvent(new VisitEnded(token.getAppointmentId(), switch (token.getStatus()) {
                case COMPLETED -> VisitEnded.Outcome.COMPLETED;
                case NO_SHOW -> VisitEnded.Outcome.NO_SHOW;
                default -> VisitEnded.Outcome.CANCELLED;
            }));
        }
    }

    /** Only after the commit, so an attempt that failed is not counted. No hospital in the tags: metrics are not tenant data. */
    private void measure(QueueToken token, String type) {
        String lane = token.getLane().name();
        Duration waited = type.equals("CALLED") ? Duration.between(token.getQueuedAt(), token.getCalledAt()) : null;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                if (waited == null) {
                    meters.counter("queueless.tokens.issued", "lane", lane).increment();
                } else {
                    meters.timer("queueless.tokens.waited", "lane", lane).record(waited);
                }
            }
        });
    }

    /** Call once per command, last. */
    void changed(Queue queue, QueueDay day) {
        day.touch();
        outbox.add(QueueChanged.TYPE, new QueueChanged(queue.getId(), queue.getBranchId(), day.getRevision()));
    }

    private void save(QueueToken token) {
        try {
            tokens.saveAndFlush(token);
        } catch (DataIntegrityViolationException ex) {
            // Races between two queues, which do not share a lock.
            switch (Constraints.violated(ex)) {
                case "queue_token_doctor_busy" -> throw new BusinessException(ErrorCode.DOCTOR_BUSY);
                case "queue_token_patient_once" -> throw new BusinessException(ErrorCode.ALREADY_IN_QUEUE);
                default -> throw ex;
            }
        }
    }
}
