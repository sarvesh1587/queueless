package com.queueless.auth.domain;

import java.time.Instant;
import java.util.UUID;

import com.queueless.shared.persistence.BaseEntity;
import jakarta.persistence.Entity;

@Entity
public class PasswordResetToken extends BaseEntity {

    private UUID userId;

    private String tokenHash;

    private Instant expiresAt;

    private Instant usedAt;

    protected PasswordResetToken() {
    }

    public PasswordResetToken(UUID userId, String tokenHash, Instant expiresAt) {
        this.userId = userId;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
    }

    public boolean isUsableAt(Instant now) {
        return usedAt == null && expiresAt.isAfter(now);
    }

    public UUID getUserId() {
        return userId;
    }
}
