package com.queueless.notification.api;

import java.util.Map;
import java.util.UUID;

/**
 * Asks for a message to be sent. The request is saved with the caller's transaction and carried out afterwards, so
 * nobody is told about something that was rolled back, and a mail server that is down delays nothing.
 */
public interface Notifications {

    /** Details must not contain the patient's name or contact data: they pass through the message broker. */
    void toPatient(UUID patientId, NotificationType type, Map<String, String> details);

    void toUser(UUID userId, NotificationType type, Map<String, String> details);
}
