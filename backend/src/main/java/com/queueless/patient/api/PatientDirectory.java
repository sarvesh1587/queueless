package com.queueless.patient.api;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface PatientDirectory {

    record PatientInfo(UUID id, String number, String fullName, String phone, UUID userId) {

        /** Names and numbers never reach a log. */
        @Override
        public String toString() {
            return "PatientInfo[" + id + "]";
        }
    }

    Optional<PatientInfo> find(UUID patientId);

    /** The record the signed-in person has in the active hospital. */
    Optional<PatientInfo> ofUser(UUID userId);

    Map<UUID, PatientInfo> findAll(Collection<UUID> patientIds);
}
