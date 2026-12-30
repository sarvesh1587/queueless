package com.queueless.auth.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.auth.domain.AppUser;
import com.queueless.auth.persistence.AppUserRepository;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.RateLimiter;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Proves that the person who signed up reads the address they gave. Until then nothing about a visit is emailed there,
 * and {@link AccountsService#findOrInvite} does not trust the account.
 */
@Service
@Transactional
public class EmailVerificationService {

    static final Duration LINK_TTL = Duration.ofDays(2);

    private final AppUserRepository users;
    private final RateLimiter limiter;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final JdbcClient jdbc;
    private final Clock clock;

    EmailVerificationService(AppUserRepository users, RateLimiter limiter, AuditRecorder audit,
                             ApplicationEventPublisher events, JdbcClient jdbc, Clock clock) {
        this.users = users;
        this.limiter = limiter;
        this.audit = audit;
        this.events = events;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    record LinkRequested(String email, String rawToken) {

        @Override
        public String toString() {
            return "LinkRequested[masked]";
        }
    }

    void sendLink(AppUser user) {
        String rawToken = OpaqueToken.generate();
        jdbc.sql("INSERT INTO email_verification_token (token_hash, user_id, expires_at) VALUES (?, ?, ?)")
                .params(OpaqueToken.hash(rawToken), user.getId(),
                        clock.instant().plus(LINK_TTL).atOffset(ZoneOffset.UTC)).update();
        events.publishEvent(new LinkRequested(user.getEmail(), rawToken));
    }

    public void sendAgain(UUID userId) {
        limiter.acquire("verify-email:" + userId, 3, Duration.ofHours(1));
        users.findById(userId).filter(user -> !user.isEmailVerified()).ifPresent(this::sendLink);
    }

    /** Works without being signed in, because the email is often opened on another device. */
    public void verify(String rawToken) {
        Instant now = clock.instant();
        UUID userId = jdbc.sql("""
                UPDATE email_verification_token SET used_at = now()
                WHERE token_hash = ? AND used_at IS NULL AND expires_at > ? RETURNING user_id
                """).params(OpaqueToken.hash(rawToken), now.atOffset(ZoneOffset.UTC)).query(UUID.class).optional()
                .orElseThrow(() -> new BusinessException(ErrorCode.VERIFY_LINK_INVALID));
        users.findForUpdate(userId).orElseThrow().confirmEmail(now);
        audit.record(userId, "EMAIL_CONFIRMED", "USER", userId);
    }
}
