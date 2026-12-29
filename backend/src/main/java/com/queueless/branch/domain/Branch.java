package com.queueless.branch.domain;

import java.util.UUID;

import com.queueless.shared.persistence.EditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import org.hibernate.annotations.TenantId;

@Entity
public class Branch extends EditableEntity {

    @TenantId
    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    private String name;

    private String code;

    private String timezone;

    private String address;

    private boolean active;

    protected Branch() {
    }

    public Branch(String name, String code, String timezone, String address) {
        this.code = code;
        this.active = true;
        edit(name, timezone, address, true);
    }

    /** The code is fixed, because it is printed and quoted. */
    public final void edit(String name, String timezone, String address, boolean active) {
        this.name = name.strip();
        this.timezone = timezone;
        this.address = address == null || address.isBlank() ? null : address.strip();
        this.active = active;
    }

    public String getName() {
        return name;
    }

    public String getCode() {
        return code;
    }

    public String getTimezone() {
        return timezone;
    }

    public String getAddress() {
        return address;
    }

    public boolean isActive() {
        return active;
    }
}
