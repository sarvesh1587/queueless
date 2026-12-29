package com.queueless.appointment.application;

import java.time.Instant;
import java.util.UUID;

/** Payload of the event {@value #TYPE}: a booked or offered time has become free again. */
record SlotFreed(UUID doctorId, Instant start, Instant end) {

    static final String TYPE = "slot.freed";
}
