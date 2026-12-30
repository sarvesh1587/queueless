package com.queueless.patient.application;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.queueless.auth.api.Accounts;
import com.queueless.notification.api.Contacts;
import com.queueless.patient.api.PatientDirectory;
import org.springframework.stereotype.Component;

/** Prefers the contact details people keep in their own account over what was typed at the desk. */
@Component
class PatientContacts implements Contacts.OfPatients {

    private final PatientDirectory patients;
    private final Accounts accounts;

    PatientContacts(PatientDirectory patients, Accounts accounts) {
        this.patients = patients;
        this.accounts = accounts;
    }

    @Override
    public Optional<Contacts.Contact> ofPatient(UUID patientId) {
        return patients.find(patientId).map(patient -> {
            if (patient.userId() == null) {
                return new Contacts.Contact(null, null, patient.phone());
            }
            Map<UUID, Accounts.Person> people = accounts.people(List.of(patient.userId()));
            Accounts.Person person = people.get(patient.userId());
            return new Contacts.Contact(person.id(), person.reachableEmail(),
                    person.phone() == null ? patient.phone() : person.phone());
        });
    }
}
