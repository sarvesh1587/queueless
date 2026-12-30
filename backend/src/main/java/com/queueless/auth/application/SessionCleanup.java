package com.queueless.auth.application;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Removes sessions and emailed links that can no longer be used. A month later nobody asks what they were. */
@Component
public class SessionCleanup {

    private static final Duration KEPT = Duration.ofDays(30);

    private final JdbcClient jdbc;
    private final Clock clock;

    SessionCleanup(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Scheduled(initialDelay = 90_000, fixedDelay = 3_600_000)
    public void removeExpired() {
        var before = clock.instant().minus(KEPT).atOffset(ZoneOffset.UTC);
        jdbc.sql("DELETE FROM user_session WHERE expires_at < ?").param(before).update();
        jdbc.sql("DELETE FROM email_verification_token WHERE expires_at < ?").param(before).update();
        jdbc.sql("DELETE FROM password_reset_token WHERE expires_at < ?").param(before).update();
    }
}
