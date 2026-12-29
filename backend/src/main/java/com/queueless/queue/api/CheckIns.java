package com.queueless.queue.api;

import java.time.Instant;
import java.util.UUID;

/** Lets the appointment module put a patient who has arrived in line, inside its own transaction. */
public interface CheckIns {

    record BookedVisit(UUID appointmentId, UUID patientId, UUID doctorId, UUID departmentId, UUID consultationTypeId,
                       Instant bookedFor) {
    }

    /** Uses the doctor's own queue, or the shared queue of the department when the doctor has none. */
    void arrive(UUID actorId, BookedVisit visit);
}
