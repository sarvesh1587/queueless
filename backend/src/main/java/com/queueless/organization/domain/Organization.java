package com.queueless.organization.domain;

import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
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

    private String contactName;

    private String contactEmail;

    private String contactPhone;

    protected Organization() {
    }

    /** A hospital that asked to join. It can do nothing until a super admin activates it. */
    public static Organization application(String name, String slug, String contactName, String contactEmail,
                                           String contactPhone) {
        Organization organization = new Organization();
        organization.name = name.strip();
        organization.slug = slug;
        organization.status = Status.PENDING;
        organization.contactName = contactName.strip();
        organization.contactEmail = contactEmail.strip();
        organization.contactPhone = contactPhone;
        return organization;
    }

    public void changeStatus(Status next) {
        if (next == Status.PENDING || next == status) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "A hospital can only be activated or suspended.");
        }
        status = next;
    }

    public String getSlug() {
        return slug;
    }

    public String getContactName() {
        return contactName;
    }

    public String getContactEmail() {
        return contactEmail;
    }

    public String getContactPhone() {
        return contactPhone;
    }

    public String getName() {
        return name;
    }

    public Status getStatus() {
        return status;
    }
}
