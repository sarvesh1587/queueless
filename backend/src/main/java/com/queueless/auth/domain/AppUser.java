package com.queueless.auth.domain;

import java.time.Instant;
import java.util.Locale;

import com.queueless.shared.persistence.EditableEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

@Entity
public class AppUser extends EditableEntity {

    public enum Status { ACTIVE, DISABLED }

    private String email;

    private String fullName;

    private String phone;

    private String passwordHash;

    @Enumerated(EnumType.STRING)
    private Status status = Status.ACTIVE;

    private int failedAttempts;

    private Instant lockedUntil;

    private Instant emailVerifiedAt;

    protected AppUser() {
    }

    public AppUser(String email, String fullName, String phone, String passwordHash) {
        this.email = normalizeEmail(email);
        this.passwordHash = passwordHash;
        updateProfile(fullName, phone);
    }

    public static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    public final void updateProfile(String fullName, String phone) {
        this.fullName = fullName.strip();
        this.phone = phone == null || phone.isBlank() ? null : phone.strip();
    }

    public boolean isActive() {
        return status == Status.ACTIVE;
    }

    public void changeStatus(Status next) {
        this.status = next;
    }

    public Status getStatus() {
        return status;
    }

    public boolean isLockedAt(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /** A new password also ends a lockout: the owner has just proved control of the email address. */
    public void changePassword(String newHash) {
        this.passwordHash = newHash;
        clearFailedAttempts();
    }

    /** Keeps the first time. */
    public void confirmEmail(Instant now) {
        if (emailVerifiedAt == null) {
            emailVerifiedAt = now;
        }
    }

    public boolean isEmailVerified() {
        return emailVerifiedAt != null;
    }

    public void clearFailedAttempts() {
        this.failedAttempts = 0;
        this.lockedUntil = null;
    }

    public String getEmail() {
        return email;
    }

    public String getFullName() {
        return fullName;
    }

    public String getPhone() {
        return phone;
    }

    public String getPasswordHash() {
        return passwordHash;
    }
}
