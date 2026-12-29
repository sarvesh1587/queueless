package com.queueless.queue.application;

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
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Saves a change together with its history entry, and tells the rest of the application. */
@Component
class QueueJournal {

    private final QueueTokenRepository tokens;
    private final JdbcClient jdbc;
    private final ApplicationEventPublisher events;
    private final Outbox outbox;

    QueueJournal(QueueTokenRepository tokens, JdbcClient jdbc, ApplicationEventPublisher events, Outbox outbox) {
        this.tokens = tokens;
        this.jdbc = jdbc;
        this.events = events;
        this.outbox = outbox;
    }

    void record(QueueToken token, String type, TokenStatus from, UUID actorId, String reason) {
        save(token);
        jdbc.sql("""
                INSERT INTO queue_event (organization_id, token_id, type, from_status, to_status, actor_id, reason)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """).params(TenantContext.get(), token.getId(), type, from == null ? null : from.name(),
                token.getStatus().name(), actorId, reason == null || reason.isBlank() ? null : reason.strip()).update();
        if (token.getAppointmentId() != null && token.getStatus().isFinal()) {
            events.publishEvent(new VisitEnded(token.getAppointmentId(), switch (token.getStatus()) {
                case COMPLETED -> VisitEnded.Outcome.COMPLETED;
                case NO_SHOW -> VisitEnded.Outcome.NO_SHOW;
                default -> VisitEnded.Outcome.CANCELLED;
            }));
        }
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
