package com.queueless.organization.application;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;

import com.queueless.organization.api.EachHospital;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Forgets the stored answers to commands after a day. A retry comes within seconds, not days. */
@Component
public class AnswerCleanup {

    private final EachHospital hospitals;
    private final TransactionTemplate transaction;
    private final JdbcClient jdbc;
    private final Clock clock;

    AnswerCleanup(EachHospital hospitals, TransactionTemplate transaction, JdbcClient jdbc, Clock clock) {
        this.hospitals = hospitals;
        this.transaction = transaction;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Scheduled(initialDelay = 150_000, fixedDelay = 3_600_000)
    public void removeOld() {
        // Row-level security needs the hospital, which is set at the start of each transaction.
        hospitals.run("answers", organizationId -> transaction.executeWithoutResult(status ->
                jdbc.sql("DELETE FROM idempotency_key WHERE created_at < ?")
                        .param(clock.instant().minus(Duration.ofDays(1)).atOffset(ZoneOffset.UTC)).update()));
    }
}
