package com.queueless.auth.application;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.stream.Stream;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.auth.domain.AppUser;
import com.queueless.auth.domain.Totp;
import com.queueless.auth.persistence.AppUserRepository;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.FieldCipher;
import com.queueless.shared.security.RateLimiter;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A second proof at sign-in: a code from an authenticator app, or one of ten recovery codes when the phone is lost. */
@Service
@Transactional
public class TwoFactorService {

    private static final int RECOVERY_CODES = 10;

    private final AppUserRepository users;
    private final PasswordEncoder passwords;
    private final FieldCipher cipher;
    private final RateLimiter limiter;
    private final AuditRecorder audit;
    private final JdbcClient jdbc;
    private final Clock clock;

    TwoFactorService(AppUserRepository users, PasswordEncoder passwords, FieldCipher cipher, RateLimiter limiter,
                     AuditRecorder audit, JdbcClient jdbc, Clock clock) {
        this.users = users;
        this.passwords = passwords;
        this.cipher = cipher;
        this.limiter = limiter;
        this.audit = audit;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** The same secret twice: as text to type, and as the address inside the QR code. */
    public record Setup(String secret, String uri) {

        @Override
        public String toString() {
            return "Setup[masked]";
        }
    }

    @Transactional(readOnly = true)
    public boolean isOn(UUID userId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM two_factor WHERE user_id = ? AND confirmed_at IS NOT NULL)")
                .param(userId).query(Boolean.class).single();
    }

    @Transactional(readOnly = true)
    public int recoveryCodesLeft(UUID userId) {
        return jdbc.sql("SELECT count(*) FROM two_factor_recovery_code WHERE user_id = ?")
                .param(userId).query(Integer.class).single();
    }

    /** Asks for the password, so an unlocked computer is not enough to lock its owner out. */
    public Setup begin(UUID userId, String password) {
        AppUser user = checkPassword(userId, password);
        if (!user.isEmailVerified()) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "Confirm your email address first.");
        }
        String secret = Totp.newSecret();
        int saved = jdbc.sql("""
                INSERT INTO two_factor (user_id, secret) VALUES (?, ?)
                ON CONFLICT (user_id) DO UPDATE SET secret = excluded.secret WHERE two_factor.confirmed_at IS NULL
                """).params(userId, cipher.encrypt(secret, userId.toString())).update();
        if (saved == 0) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "Two-step sign-in is already on.");
        }
        String label = URLEncoder.encode("QueueLess:" + user.getEmail(), StandardCharsets.UTF_8).replace("+", "%20");
        return new Setup(secret, "otpauth://totp/%s?secret=%s&issuer=QueueLess".formatted(label, secret));
    }

    /** Turns it on once a first code proves that the app has the secret. The recovery codes are shown only here. */
    public List<String> confirm(UUID userId, String code) {
        limit(userId);
        if (isOn(userId)) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "Two-step sign-in is already on.");
        }
        if (!acceptsAppCode(userId, code.strip())) {
            throw new BusinessException(ErrorCode.TWO_FACTOR_INVALID);
        }
        jdbc.sql("UPDATE two_factor SET confirmed_at = now() WHERE user_id = ?").param(userId).update();
        List<String> codes = Stream.generate(() -> Totp.randomBase32(16)).limit(RECOVERY_CODES).toList();
        codes.forEach(each -> jdbc.sql("INSERT INTO two_factor_recovery_code (user_id, code_hash) VALUES (?, ?)")
                .params(userId, OpaqueToken.hash(each)).update());
        audit.record(userId, "TWO_FACTOR_ON", "USER", userId);
        return codes.stream().map(each -> each.replaceAll("(.{4})(?!$)", "$1-")).toList();
    }

    public void turnOff(UUID userId, String password, String code) {
        checkPassword(userId, password);
        if (!accepts(userId, code)) {
            throw new BusinessException(ErrorCode.TWO_FACTOR_INVALID);
        }
        remove(userId);
        audit.record(userId, "TWO_FACTOR_OFF", "USER", userId);
    }

    void remove(UUID userId) {
        jdbc.sql("DELETE FROM two_factor WHERE user_id = ?").param(userId).update();
    }

    /** Uses the code up: neither kind is accepted a second time, also when two requests bring it at once. */
    boolean accepts(UUID userId, String code) {
        String typed = code.strip();
        if (typed.matches("\\d{6}")) {
            return acceptsAppCode(userId, typed);
        }
        String recovery = typed.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        boolean used = jdbc.sql("DELETE FROM two_factor_recovery_code WHERE user_id = ? AND code_hash = ?")
                .params(userId, OpaqueToken.hash(recovery)).update() == 1;
        if (used) {
            audit.record(userId, "RECOVERY_CODE_USED", "USER", userId);
        }
        return used;
    }

    private boolean acceptsAppCode(UUID userId, String code) {
        OptionalLong step = jdbc.sql("SELECT secret FROM two_factor WHERE user_id = ?").param(userId)
                .query(String.class).optional()
                .map(secret -> Totp.matchingStep(cipher.decrypt(secret, userId.toString()), code, clock.instant()))
                .orElse(OptionalLong.empty());
        return step.isPresent() && jdbc.sql(
                        "UPDATE two_factor SET last_used_step = ? WHERE user_id = ? AND last_used_step < ?")
                .params(step.getAsLong(), userId, step.getAsLong()).update() == 1;
    }

    private AppUser checkPassword(UUID userId, String password) {
        limit(userId);
        AppUser user = users.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (!passwords.matches(password, user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.PASSWORD_WRONG);
        }
        return user;
    }

    private void limit(UUID userId) {
        limiter.acquire("two-factor:" + userId, 10, Duration.ofMinutes(15));
    }
}
