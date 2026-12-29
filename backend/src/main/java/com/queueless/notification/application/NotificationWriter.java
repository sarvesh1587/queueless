package com.queueless.notification.application;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.queueless.notification.api.Contacts;
import com.queueless.notification.api.Contacts.Contact;
import com.queueless.notification.api.NotificationCreated;
import com.queueless.notification.api.NotificationType;
import com.queueless.notification.api.NotificationType.Channel;
import com.queueless.notification.application.NotificationService.Request;
import com.queueless.shared.messaging.Event;
import com.queueless.shared.messaging.EventConsumer;
import com.queueless.shared.messaging.Outbox;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Turns a request into a message in the inbox and one delivery for each channel that can reach the person. */
@Component
class NotificationWriter implements EventConsumer {

    private final Contacts.OfPatients patients;
    private final Contacts.OfUsers users;
    private final Outbox outbox;
    private final JdbcClient jdbc;
    private final JsonMapper json;

    NotificationWriter(Contacts.OfPatients patients, Contacts.OfUsers users, Outbox outbox, JdbcClient jdbc,
                       JsonMapper json) {
        this.patients = patients;
        this.users = users;
        this.outbox = outbox;
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public String name() {
        return "notifications";
    }

    @Override
    public Set<String> types() {
        return Set.of(NotificationService.REQUESTED);
    }

    @Override
    public void handle(Event event, boolean lastAttempt) {
        Request request = json.treeToValue(event.payload(), Request.class);
        Optional<Contact> found = request.patientId() != null
                ? patients.ofPatient(request.patientId()) : users.ofUser(request.userId());
        if (found.isEmpty()) {
            return;
        }
        Contact contact = found.get();
        List<Channel> channels = reachable(request.type(), contact);
        if (channels.isEmpty()) {
            return;
        }
        UUID id = jdbc.sql("""
                INSERT INTO notification (organization_id, event_id, user_id, patient_id, type, title, body)
                VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id
                """).params(event.organizationId(), event.id(), contact.userId(), request.patientId(),
                request.type().name(), request.type().title(), fill(request.type().body(), request.details()))
                .query(UUID.class).single();
        for (Channel channel : channels) {
            boolean inApp = channel == Channel.IN_APP;
            UUID delivery = jdbc.sql("""
                    INSERT INTO notification_delivery (organization_id, notification_id, channel, status, attempts)
                    VALUES (?, ?, ?, ?, ?) RETURNING id
                    """).params(event.organizationId(), id, channel.name(), inApp ? "SENT" : "PENDING", inApp ? 1 : 0)
                    .query(UUID.class).single();
            if (!inApp) {
                outbox.add(DeliveryWorker.REQUESTED, new DeliveryWorker.Request(delivery));
            }
        }
        if (contact.userId() != null) {
            outbox.add(NotificationCreated.TYPE, new NotificationCreated(id, contact.userId()));
        }
    }

    private static List<Channel> reachable(NotificationType type, Contact contact) {
        List<Channel> channels = new ArrayList<>();
        for (Channel channel : EnumSet.allOf(Channel.class)) {
            boolean possible = switch (channel) {
                case IN_APP -> contact.userId() != null;
                case EMAIL -> contact.email() != null;
                case SMS -> contact.phone() != null;
            };
            if (possible && type.channels().contains(channel)) {
                channels.add(channel);
            }
        }
        return channels;
    }

    static String fill(String template, Map<String, String> details) {
        String text = template;
        for (Map.Entry<String, String> detail : details.entrySet()) {
            text = text.replace("{" + detail.getKey() + "}", detail.getValue());
        }
        return text;
    }
}
