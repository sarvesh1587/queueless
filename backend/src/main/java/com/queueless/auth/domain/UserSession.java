package com.queueless.auth.domain;

import java.time.Instant;
import java.util.UUID;

import com.queueless.shared.persistence.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** One sign-in on one browser, and the role it is currently acting in. */
@Entity
public class UserSession extends BaseEntity {

    public enum RevokedReason { SIGNED_OUT, TOKEN_REUSED, PASSWORD_RESET, ACCOUNT_DISABLED }

    private UUID userId;

    private UUID roleAssignmentId;

    private Instant expiresAt;

    private Instant revokedAt;

    @Enumerated(EnumType.STRING)
    private RevokedReason revokedReason;

    protected UserSession() {
    }

    public UserSession(UUID userId, UUID roleAssignmentId, Instant expiresAt) {
        this.userId = userId;
        this.roleAssignmentId = roleAssignmentId;
        this.expiresAt = expiresAt;
    }

    public boolean isLiveAt(Instant now) {
        return revokedAt == null && expiresAt.isAfter(now);
    }

    public void revoke(RevokedReason reason, Instant now) {
        if (revokedAt == null) {
            revokedAt = now;
            revokedReason = reason;
        }
    }

    public void actAs(UUID roleAssignmentId) {
        this.roleAssignmentId = roleAssignmentId;
    }

    public UUID getUserId() {
        return userId;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
