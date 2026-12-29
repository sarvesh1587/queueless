package com.queueless.notification.api;

import java.util.Optional;
import java.util.UUID;

/** How to reach people. The modules that own the data implement the two parts. */
public final class Contacts {

    private Contacts() {
    }

    /** Any part may be missing: a walk-in patient often has only a phone number. */
    public record Contact(UUID userId, String email, String phone) {
        @Override
        public String toString() {
            return "Contact[masked]";
        }
    }

    /** Implemented by the auth module. */
    public interface OfUsers {
        Optional<Contact> ofUser(UUID userId);
    }

    /** Implemented by the patient module, for the active hospital. */
    public interface OfPatients {
        Optional<Contact> ofPatient(UUID patientId);
    }
}
