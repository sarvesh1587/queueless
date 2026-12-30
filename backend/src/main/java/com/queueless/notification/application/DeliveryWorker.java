package com.queueless.notification.application;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.queueless.notification.api.Contacts;
import com.queueless.notification.api.Contacts.Contact;
import com.queueless.notification.api.EmailMessage;
import com.queueless.notification.api.EmailSender;
import com.queueless.shared.messaging.Event;
import com.queueless.shared.messaging.EventConsumer;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends one message over one outside channel and records what really happened. A mail server offers no transaction, so
 * if the application stops right after sending, the message can go out twice, but it is never silently lost.
 */
@Component
class DeliveryWorker implements EventConsumer {

    static final String REQUESTED = "notification.delivery";

    record Request(UUID deliveryId) {
    }

    private record Delivery(UUID id, String channel, String title, String body, UUID userId, UUID patientId) {
    }

    private final EmailSender email;
    private final SmsSender sms;
    private final Contacts.OfPatients patients;
    private final Contacts.OfUsers users;
    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final MeterRegistry meters;
    private final TransactionTemplate separately;

    DeliveryWorker(EmailSender email, SmsSender sms, Contacts.OfPatients patients, Contacts.OfUsers users,
                   JdbcClient jdbc, JsonMapper json, PlatformTransactionManager transactions, MeterRegistry meters) {
        this.email = email;
        this.sms = sms;
        this.patients = patients;
        this.users = users;
        this.jdbc = jdbc;
        this.json = json;
        this.meters = meters;
        this.separately = new TransactionTemplate(transactions);
        this.separately.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public String name() {
        return "deliveries";
    }

    @Override
    public Set<String> types() {
        return Set.of(REQUESTED);
    }

    @Override
    public void handle(Event event, boolean lastAttempt) {
        UUID id = json.treeToValue(event.payload(), Request.class).deliveryId();
        Optional<Delivery> open = jdbc.sql("""
                SELECT d.id, d.channel, n.title, n.body, n.user_id, n.patient_id
                FROM notification_delivery d JOIN notification n ON n.id = d.notification_id
                WHERE d.id = ? AND d.status IN ('PENDING', 'FAILED')
                """).param(id).query(Delivery.class).optional();
        if (open.isEmpty()) {
            return;
        }
        try {
            boolean delivered = send(open.get());
            jdbc.sql("""
                    UPDATE notification_delivery SET status = ?, attempts = attempts + 1, last_error = NULL,
                        updated_at = now() WHERE id = ?
                    """).params(delivered ? "SENT" : "CAPTURED", id).update();
            count(open.get(), delivered ? "sent" : "captured");
        } catch (RuntimeException ex) {
            // Kept although this attempt rolls back. Only the type, because the text can name the recipient.
            separately.executeWithoutResult(status -> jdbc.sql("""
                    UPDATE notification_delivery SET status = ?, attempts = attempts + 1, last_error = ?,
                        updated_at = now() WHERE id = ?
                    """).params(lastAttempt ? "FAILED" : "PENDING", ex.getClass().getSimpleName(), id).update());
            count(open.get(), "failed");
            throw ex;
        }
    }

    private void count(Delivery delivery, String outcome) {
        meters.counter("queueless.deliveries", "channel", delivery.channel(), "outcome", outcome).increment();
    }

    /** True when the message really left the building. */
    private boolean send(Delivery delivery) {
        Contact contact = (delivery.patientId() != null ? patients.ofPatient(delivery.patientId())
                : users.ofUser(delivery.userId())).orElseThrow();
        if (delivery.channel().equals("EMAIL")) {
            email.send(new EmailMessage(contact.email(), delivery.title(), delivery.body() + "\n"));
            return email.delivers();
        }
        sms.send(contact.phone(), "QueueLess: " + delivery.title() + ". " + delivery.body());
        return sms.delivers();
    }
}
