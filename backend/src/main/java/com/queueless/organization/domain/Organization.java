package com.queueless.organization.domain;

import com.queueless.shared.persistence.EditableEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

@Entity
public class Organization extends EditableEntity {

    public enum Status { PENDING, ACTIVE, SUSPENDED }

    private String name;

    private String slug;

    @Enumerated(EnumType.STRING)
    private Status status;

    protected Organization() {
    }

    public String getName() {
        return name;
    }

    public Status getStatus() {
        return status;
    }
}
