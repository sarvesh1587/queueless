package com.queueless.auth.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.auth.domain.AppUser;
import com.queueless.auth.persistence.AppUserRepository;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.RateLimiter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Registration and sign-in. Passwords are hashed outside any transaction, because hashing is slow by design. */
@Service
public class AccountService {

    private static final int ACCOUNT_LIMIT = 5;
    private static final int IP_LIMIT = 20;
    private static final Duration WINDOW = Duration.ofMinutes(15);
    private static final int REGISTRATIONS_PER_IP = 20;
    private static final Duration REGISTRATION_WINDOW = Duration.ofHours(1);

    private final AppUserRepository users;
    private final SessionService sessions;
    private final PasswordEncoder passwords;
    private final RateLimiter limiter;
    private final AuditRecorder audit;
    private final TransactionTemplate transaction;
    private final Clock clock;
    /** Checked when the email is unknown, so both cases take the same time. */
    private final String decoyHash;

    AccountService(AppUserRepository users, SessionService sessions, PasswordEncoder passwords, RateLimiter limiter,
                   AuditRecorder audit, TransactionTemplate transaction, Clock clock) {
        this.users = users;
        this.sessions = sessions;
        this.passwords = passwords;
        this.limiter = limiter;
        this.audit = audit;
        this.transaction = transaction;
        this.clock = clock;
        this.decoyHash = passwords.encode(OpaqueToken.generate());
    }

    public IssuedTokens register(String email, String fullName, String phone, String password, String ip) {
        limiter.acquire("register:ip:" + ip, REGISTRATIONS_PER_IP, REGISTRATION_WINDOW);
        String normalized = AppUser.normalizeEmail(email);
        if (users.findByNormalizedEmail(normalized).isPresent()) {
            throw new BusinessException(ErrorCode.EMAIL_ALREADY_REGISTERED);
        }
        String hash = passwords.encode(password);
        UUID userId;
        try {
            userId = users.save(new AppUser(normalized, fullName, phone, hash)).getId();
        } catch (DataIntegrityViolationException ex) {
            // Two sign-ups with the same email at once: the unique index let one through.
            throw new BusinessException(ErrorCode.EMAIL_ALREADY_REGISTERED);
        }
        return sessions.open(userId, "REGISTERED", AppUser::isActive).orElseThrow();
    }

    public IssuedTokens signIn(String email, String password, String ip) {
        String normalized = AppUser.normalizeEmail(email);
        // Hashed so that Redis holds no email addresses.
        String accountKey = "login:account:" + OpaqueToken.hash(normalized);
        String ipKey = "login:ip:" + ip;
        limiter.acquire(ipKey, IP_LIMIT, WINDOW);
        limiter.acquire(accountKey, ACCOUNT_LIMIT, WINDOW);

        Optional<AppUser> found = users.findByNormalizedEmail(normalized);
        if (found.map(user -> user.isLockedAt(clock.instant())).orElse(false)) {
            throw new BusinessException(ErrorCode.TOO_MANY_ATTEMPTS);
        }
        String hash = found.map(AppUser::getPasswordHash).orElse(decoyHash);
        if (!passwords.matches(password, hash)) {
            recordFailure(found.map(AppUser::getId).orElse(null));
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        IssuedTokens tokens = found
                .flatMap(user -> sessions.open(user.getId(), "SIGNED_IN",
                        current -> current.isActive() && current.getPasswordHash().equals(hash)))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));
        limiter.reset(accountKey);
        limiter.release(ipKey);
        return tokens;
    }

    private void recordFailure(UUID userId) {
        transaction.executeWithoutResult(status -> {
            if (userId != null) {
                Instant now = clock.instant();
                users.countFailedAttempt(userId, now, ACCOUNT_LIMIT, now.plus(WINDOW));
            }
            audit.record(userId, "SIGN_IN_FAILED", "USER", userId);
        });
    }
}
