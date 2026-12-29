package com.queueless.notification.api;

import java.util.UUID;

/** Payload of the event {@value #TYPE}, for showing a new notification at once. */
public record NotificationCreated(UUID notificationId, UUID userId) {

    public static final String TYPE = "notification.created";
}
