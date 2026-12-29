package com.queueless.sample;

import java.time.LocalTime;
import java.time.ZoneId;

import com.queueless.support.Browser;
import com.queueless.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class SampleHospitalIT extends IntegrationTest {

    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private PasswordEncoder encoder;

    @Test
    void everyRoleFindsSomethingToSeeAndASecondStartAddsNothing() throws Exception {
        clock.moveToNext(LocalTime.of(12, 0));
        SampleHospital sample = new SampleHospital(appDb, transaction, encoder, PASSWORD,
                ZoneId.of("Asia/Kolkata"), clock);
        sample.run(null);
        sample.run(null);
        assertThat(ownerDb.sql("SELECT count(*) FROM organization WHERE slug = ?").param(SampleHospital.SLUG)
                .query(Integer.class).single()).isOne();

        Browser reception = signedInAs("reception" + SampleHospital.DOMAIN);
        String branch = reception.get("/api/v1/branches").expectStatus(200).json("$[0].id");
        Integer lanes = reception.get("/api/v1/queues/live?branchId=" + branch).expectStatus(200).json("$.length()");
        Integer waiting = reception.get("/api/v1/queues/live?branchId=" + branch).json("$[0].waiting");
        assertThat(lanes).isEqualTo(3);
        assertThat(waiting).isPositive();

        Integer served = signedInAs("admin" + SampleHospital.DOMAIN)
                .get("/api/v1/analytics/report?from=" + clock.today().minusDays(30) + "&to=" + clock.today())
                .expectStatus(200).json("$.summary.served");
        assertThat(served).isGreaterThan(1000);

        Integer visits = signedInAs("patient" + SampleHospital.DOMAIN).get("/api/v1/me/appointments")
                .expectStatus(200).json("$.length()");
        assertThat(visits).isPositive();
        assertThat(signedInAs("meera" + SampleHospital.DOMAIN).get("/api/v1/doctors/me/summary").expectStatus(200)
                .<Integer>json("$.served")).isPositive();
    }
}
