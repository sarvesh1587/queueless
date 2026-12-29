package com.queueless.shared.persistence;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;
import org.hibernate.annotations.UpdateTimestamp;

/** A record people edit: the version turns a lost update into a 409. */
@MappedSuperclass
public abstract class EditableEntity extends BaseEntity {

    @Version
    private int version;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    public int getVersion() {
        return version;
    }
}
