package com.queueless.queue.api;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Booked patients who are not here yet, so that estimates leave room for them. Implemented by the appointment module. */
public interface ExpectedArrivals {

    record Arrival(UUID appointmentId, UUID consultationTypeId, Instant startsAt) {
    }

    List<Arrival> between(Collection<UUID> doctorIds, Instant from, Instant to);
}
