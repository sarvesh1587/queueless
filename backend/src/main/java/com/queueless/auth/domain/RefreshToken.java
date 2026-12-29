package com.queueless.auth.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.queueless.shared.persistence.BaseEntity;
import jakarta.persistence.Entity;

/** Good for one use. Only its hash is stored, so a copy of the database cannot be used to sign in. */
@Entity
public class RefreshToken extends BaseEntity {

    private UUID sessionId;

    private String tokenHash;

    private Instant expiresAt;

    private Instant usedAt;

    protected RefreshToken() {
    }

    public RefreshToken(UUID sessionId, String tokenHash, Instant expiresAt) {
        this.sessionId = sessionId;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
    }

    public boolean isExpiredAt(Instant now) {
        return !expiresAt.isAfter(now);
    }

    /** Two tabs may refresh together, so a second use is suspicious only after a short grace period. */
    public boolean isReplayedAt(Instant now, Duration grace) {
        return usedAt != null && usedAt.plus(grace).isBefore(now);
    }

    public void markUsed(Instant now) {
        if (usedAt == null) {
            usedAt = now;
        }
    }

    public UUID getSessionId() {
        return sessionId;
    }
}
