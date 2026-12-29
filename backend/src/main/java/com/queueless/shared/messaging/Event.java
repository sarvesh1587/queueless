package com.queueless.shared.messaging;

import java.time.Instant;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

/** What travels through the broker. {@code organizationId} is empty for platform events. */
public record Event(UUID id, String type, UUID organizationId, Instant createdAt, JsonNode payload) {
}
