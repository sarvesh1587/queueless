package com.queueless.auth.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.queueless.auth.api.Accounts;
import com.queueless.notification.api.Contacts;
import org.springframework.stereotype.Component;

@Component
class UserContacts implements Contacts.OfUsers {

    private final Accounts accounts;

    UserContacts(Accounts accounts) {
        this.accounts = accounts;
    }

    @Override
    public Optional<Contacts.Contact> ofUser(UUID userId) {
        return Optional.ofNullable(accounts.people(List.of(userId)).get(userId))
                .map(person -> new Contacts.Contact(person.id(), person.reachableEmail(), person.phone()));
    }
}
