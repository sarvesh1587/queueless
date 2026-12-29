package com.queueless.auth.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.auth.domain.AppUser;
import com.queueless.auth.domain.RefreshToken;
import com.queueless.auth.domain.UserSession;
import com.queueless.auth.persistence.AppUserRepository;
import com.queueless.auth.persistence.RefreshTokenRepository;
import com.queueless.auth.persistence.UserSessionRepository;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.AccessTokens;
import com.queueless.shared.security.CurrentUser;
import com.queueless.shared.security.SecurityProperties;
import com.queueless.shared.tenancy.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Opens, renews, switches and ends sessions. */
@Service
public class SessionService {

    private final AppUserRepository users;
    private final UserSessionRepository sessions;
    private final RefreshTokenRepository refreshTokens;
    private final RoleContexts roleContexts;
    private final AccessTokens accessTokens;
    private final AuditRecorder audit;
    private final SecurityProperties properties;
    private final TransactionTemplate transaction;
    private final Clock clock;

    SessionService(AppUserRepository users, UserSessionRepository sessions, RefreshTokenRepository refreshTokens,
                   RoleContexts roleContexts, AccessTokens accessTokens, AuditRecorder audit,
                   SecurityProperties properties, TransactionTemplate transaction, Clock clock) {
        this.users = users;
        this.sessions = sessions;
        this.refreshTokens = refreshTokens;
        this.roleContexts = roleContexts;
        this.accessTokens = accessTokens;
        this.audit = audit;
        this.properties = properties;
        this.transaction = transaction;
        this.clock = clock;
    }

    /**
     * Starts a session in the person's first role. Empty when the account no longer passes {@code stillValid},
     * which is checked under a lock because the caller verified the password before this transaction began.
     */
    Optional<IssuedTokens> open(UUID userId, String auditAction, Predicate<AppUser> stillValid) {
        List<RoleContext> contexts = roleContexts.of(userId);
        RoleContext initial = contexts.isEmpty() ? null : contexts.getFirst();
        UUID organizationId = initial == null ? null : initial.organizationId();
        return TenantContext.callAs(organizationId, () -> transaction.execute(status -> {
            AppUser user = users.findForUpdate(userId).filter(stillValid).orElse(null);
            if (user == null) {
                return Optional.empty();
            }
            user.clearFailedAttempts();
            Instant now = clock.instant();
            UserSession session = sessions.save(new UserSession(
                    userId, initial == null ? null : initial.assignmentId(), now.plus(properties.sessionMaxAge())));
            audit.record(userId, auditAction, "USER", userId);
            return Optional.of(issue(session, now));
        }));
    }

    /**
     * Exchanges a refresh token for a new pair. A token that comes back after it was used means two parties hold it,
     * so the whole session ends. The refusal is thrown after the commit, or it would undo that.
     */
    public IssuedTokens refresh(String rawToken) {
        String hash = OpaqueToken.hash(rawToken);
        Optional<IssuedTokens> renewed = transaction.execute(status -> {
            // The session is locked before the token is read, so refresh, sign-out and replay checks run one by one.
            UserSession session = refreshTokens.findSessionId(hash).flatMap(sessions::findForUpdate).orElse(null);
            Instant now = clock.instant();
            if (session == null || !session.isLiveAt(now)) {
                return Optional.empty();
            }
            RefreshToken token = refreshTokens.findByTokenHash(hash).orElseThrow();
            if (token.isReplayedAt(now, properties.refreshReuseGrace())) {
                session.revoke(UserSession.RevokedReason.TOKEN_REUSED, now);
                audit.record(session.getUserId(), "REFRESH_TOKEN_REUSED", "SESSION", session.getId());
                return Optional.empty();
            }
            boolean active = users.findById(session.getUserId()).map(AppUser::isActive).orElse(false);
            if (token.isExpiredAt(now) || !active) {
                return Optional.empty();
            }
            token.markUsed(now);
            return Optional.of(issue(session, now));
        });
        return renewed.orElseThrow(() -> new BusinessException(ErrorCode.SESSION_EXPIRED));
    }

    /** Ends the session a refresh token belongs to. An unknown token is ignored: there is nothing left to end. */
    public void signOut(String rawToken) {
        transaction.executeWithoutResult(status -> refreshTokens.findSessionId(OpaqueToken.hash(rawToken))
                .flatMap(sessions::findForUpdate)
                .filter(session -> session.isLiveAt(clock.instant()))
                .ifPresent(session -> {
                    session.revoke(UserSession.RevokedReason.SIGNED_OUT, clock.instant());
                    audit.record(session.getUserId(), "SIGNED_OUT", "SESSION", session.getId());
                }));
    }

    /** Makes the session act in another of the person's own roles, from the next request on. */
    public void switchContext(CurrentUser user, UUID assignmentId) {
        boolean available = roleContexts.of(user.userId()).stream()
                .anyMatch(context -> context.assignmentId().equals(assignmentId));
        if (!available) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        transaction.executeWithoutResult(status -> sessions.findForUpdate(user.sessionId())
                .orElseThrow(() -> new BusinessException(ErrorCode.SESSION_EXPIRED))
                .actAs(assignmentId));
    }

    private IssuedTokens issue(UserSession session, Instant now) {
        String refreshToken = OpaqueToken.generate();
        Instant slidingExpiry = now.plus(properties.refreshTokenTtl());
        Instant expiry = slidingExpiry.isBefore(session.getExpiresAt()) ? slidingExpiry : session.getExpiresAt();
        refreshTokens.save(new RefreshToken(session.getId(), OpaqueToken.hash(refreshToken), expiry));
        return new IssuedTokens(accessTokens.issue(session.getUserId(), session.getId()), refreshToken);
    }
}
