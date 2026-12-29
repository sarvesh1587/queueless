package com.queueless.shared.jobs;

import java.time.Duration;
import java.time.LocalTime;
import java.util.UUID;

import com.queueless.auth.application.SessionCleanup;
import com.queueless.organization.application.AnswerCleanup;
import com.queueless.support.Browser;
import com.queueless.support.Hospital;
import com.queueless.support.IntegrationTest;
import com.queueless.support.Json;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class CleanupIT extends IntegrationTest {

    @Autowired
    private SessionCleanup sessions;
    @Autowired
    private AnswerCleanup answers;

    @Test
    void oldSessionsAndStoredAnswersAreRemovedAndNewOnesStay() throws Exception {
        clock.moveToNext(LocalTime.of(10, 0));
        Hospital hospital = hospital("Tidy Hospital");
        UUID queue = hospital.addQueue(hospital.doctor, "A");
        Browser desk = hospital.as("RECEPTIONIST");
        desk.command("/api/v1/queues/" + queue + "/tokens", Json.of("patientId", hospital.addPatient("Asha")))
                .expectStatus(201);
        UUID expired = ownerDb.sql("""
                INSERT INTO user_session (user_id, expires_at) VALUES (?, now() - interval '100 days') RETURNING id
                """).param(hospital.doctorUser).query(UUID.class).single();
        ownerDb.sql("INSERT INTO refresh_token (session_id, token_hash, expires_at) VALUES (?, ?, now() - interval '100 days')")
                .params(expired, "old-" + expired).update();

        sessions.removeExpired();
        answers.removeOld();
        assertThat(count("SELECT count(*) FROM refresh_token WHERE session_id = ?", expired)).isZero();
        assertThat(count("SELECT count(*) FROM idempotency_key WHERE organization_id = ?", hospital.id)).isEqualTo(1);
        desk.get("/api/v1/me").expectStatus(200);

        // Keys are stamped by the database, so the clock of the test has to move past them.
        clock.advance(Duration.ofDays(3));
        answers.removeOld();
        assertThat(count("SELECT count(*) FROM idempotency_key WHERE organization_id = ?", hospital.id)).isZero();
    }

    private int count(String sql, UUID id) {
        return ownerDb.sql(sql).param(id).query(Integer.class).single();
    }
}
