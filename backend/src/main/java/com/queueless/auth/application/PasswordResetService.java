package com.queueless.auth.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.auth.domain.AppUser;
import com.queueless.auth.domain.PasswordResetToken;
import com.queueless.auth.domain.UserSession;
import com.queueless.auth.persistence.AppUserRepository;
import com.queueless.auth.persistence.PasswordResetTokenRepository;
import com.queueless.auth.persistence.UserSessionRepository;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.RateLimiter;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PasswordResetService {

    static final Duration LINK_TTL = Duration.ofMinutes(30);

    private final AppUserRepository users;
    private final PasswordResetTokenRepository resetTokens;
    private final UserSessionRepository sessions;
    private final PasswordEncoder passwords;
    private final RateLimiter limiter;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    PasswordResetService(AppUserRepository users, PasswordResetTokenRepository resetTokens,
                         UserSessionRepository sessions, PasswordEncoder passwords, RateLimiter limiter,
                         AuditRecorder audit, ApplicationEventPublisher events, Clock clock) {
        this.users = users;
        this.resetTokens = resetTokens;
        this.sessions = sessions;
        this.passwords = passwords;
        this.limiter = limiter;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    record ResetRequested(String email, String rawToken) {

        @Override
        public String toString() {
            return "ResetRequested[masked]";
        }
    }

    /** Gives the caller no sign of whether the account exists. */
    @Transactional
    public void request(String email, String ip) {
        String normalized = AppUser.normalizeEmail(email);
        limiter.acquire("reset:ip:" + ip, 20, Duration.ofHours(1));
        limiter.acquire("reset:account:" + OpaqueToken.hash(normalized), 3, Duration.ofHours(1));
        users.findByNormalizedEmail(normalized).filter(AppUser::isActive).ifPresent(user -> {
            Instant now = clock.instant();
            resetTokens.retireAll(user.getId(), now);
            String rawToken = OpaqueToken.generate();
            resetTokens.save(new PasswordResetToken(user.getId(), OpaqueToken.hash(rawToken), now.plus(LINK_TTL)));
            audit.record(user.getId(), "PASSWORD_RESET_REQUESTED", "USER", user.getId());
            events.publishEvent(new ResetRequested(user.getEmail(), rawToken));
        });
    }

    /** Sets the new password and signs the account out everywhere. */
    @Transactional
    public void reset(String rawToken, String newPassword) {
        String tokenHash = OpaqueToken.hash(rawToken);
        UUID userId = resetTokens.findByTokenHash(tokenHash)
                .filter(token -> token.isUsableAt(clock.instant()))
                .map(PasswordResetToken::getUserId)
                .orElseThrow(PasswordResetService::invalidLink);
        String newHash = passwords.encode(newPassword);
        AppUser user = users.findForUpdate(userId).filter(AppUser::isActive)
                .orElseThrow(PasswordResetService::invalidLink);
        Instant now = clock.instant();
        // Decides the race when one link is used twice at once: only one request can retire it.
        if (resetTokens.consume(tokenHash, now) == 0) {
            throw invalidLink();
        }
        resetTokens.retireAll(userId, now);
        user.changePassword(newHash);
        user.confirmEmail(now);
        sessions.revokeAll(userId, UserSession.RevokedReason.PASSWORD_RESET, now);
        audit.record(userId, "PASSWORD_RESET", "USER", userId);
    }

    private static BusinessException invalidLink() {
        return new BusinessException(ErrorCode.RESET_LINK_INVALID);
    }
}
