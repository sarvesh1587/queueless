package com.queueless.doctor.api;

import java.time.Instant;
import java.util.UUID;

/** Raised in the transaction that records the time off. */
public record DoctorUnavailable(UUID doctorId, Instant from, Instant to) {
}
