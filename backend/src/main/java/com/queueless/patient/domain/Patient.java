package com.queueless.patient.domain;

import java.util.UUID;

import com.queueless.shared.persistence.EditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import org.hibernate.annotations.TenantId;

@Entity
public class Patient extends EditableEntity {

    public enum Sex { FEMALE, MALE, OTHER }

    @TenantId
    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(updatable = false)
    private String patientNumber;

    private UUID userId;

    private String fullName;

    private String phone;

    private Integer birthYear;

    @Enumerated(EnumType.STRING)
    private Sex sex;

    protected Patient() {
    }

    public Patient(String patientNumber, UUID userId, String fullName, String phone, Integer birthYear, Sex sex) {
        this.patientNumber = patientNumber;
        this.userId = userId;
        edit(fullName, phone, birthYear, sex);
    }

    public final void edit(String fullName, String phone, Integer birthYear, Sex sex) {
        this.fullName = fullName.strip();
        this.phone = phone;
        this.birthYear = birthYear;
        this.sex = sex;
    }

    public void linkTo(UUID userId) {
        this.userId = userId;
    }

    public String getPatientNumber() {
        return patientNumber;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getFullName() {
        return fullName;
    }

    public String getPhone() {
        return phone;
    }

    public Integer getBirthYear() {
        return birthYear;
    }

    public Sex getSex() {
        return sex;
    }
}
