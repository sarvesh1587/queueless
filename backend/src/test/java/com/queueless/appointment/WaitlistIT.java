package com.queueless.appointment;

import java.time.Duration;
import java.time.LocalTime;
import java.util.List;

import com.queueless.appointment.application.MissedVisits;
import com.queueless.appointment.application.WaitlistService;
import com.queueless.support.Browser;
import com.queueless.support.Hospital;
import com.queueless.support.IntegrationTest;
import com.queueless.support.Json;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class WaitlistIT extends IntegrationTest {

    @Autowired
    private WaitlistService waitlist;
    @Autowired
    private MissedVisits missedVisits;
    private Hospital hospital;
    private Browser desk;
    private String booked;

    @BeforeEach
    void oneBookedVisit() throws Exception {
        clock.moveToNext(LocalTime.of(10, 0));
        hospital = hospital("Waitlist Hospital");
        desk = hospital.as("RECEPTIONIST");
        booked = desk.command("/api/v1/appointments", Json.of("patientId", hospital.addPatient("Rohan"), "doctorId",
                hospital.doctor, "consultationTypeId", hospital.visitType, "startsAt", clock.todayAt(14, 0).toString()))
                .expectStatus(201).json("$.id");
    }

    private Browser waitingPatient() throws Exception {
        Browser patient = hospital.asNewPatient();
        patient.post("/api/v1/waitlist", Json.of("consultationTypeId", hospital.visitType, "dateFrom", clock.today(),
                "dateTo", clock.today())).expectStatus(204);
        return patient;
    }

    private List<String> offers(Browser patient) throws Exception {
        return patient.get("/api/v1/me/appointments").json("$[?(@.status=='OFFERED')].id");
    }

    private String offerFor(Browser patient) throws Exception {
        eventually(() -> assertThat(offers(patient)).hasSize(1));
        return offers(patient).getFirst();
    }

    private void cancelBooked() throws Exception {
        desk.post("/api/v1/appointments/" + booked + "/cancel", "{}").expectStatus(200);
    }

    @Test
    void freedTimeGoesToTheFirstInLineAndThenToTheNext() throws Exception {
        Browser asha = waitingPatient();
        Browser ravi = waitingPatient();
        cancelBooked();
        String first = offerFor(asha);
        assertThat(offers(ravi)).isEmpty();
        // Held means held: nobody else can book it, and only the person asked can answer.
        desk.command("/api/v1/appointments", Json.of("patientId", hospital.addPatient("Sunita"), "doctorId",
                hospital.doctor, "consultationTypeId", hospital.visitType, "startsAt", clock.todayAt(14, 0).toString()))
                .expectProblem(409, "SLOT_UNAVAILABLE");
        ravi.post("/api/v1/appointments/" + first + "/accept-offer", null).expectProblem(404, "NOT_FOUND");
        asha.post("/api/v1/appointments/" + first + "/confirm", null).expectStatus(422);
        asha.post("/api/v1/appointments/" + first + "/decline-offer", null).expectStatus(204);
        String second = offerFor(ravi);
        ravi.post("/api/v1/appointments/" + second + "/accept-offer", null).expectStatus(204);
        assertThat(ravi.get("/api/v1/appointments/" + second).<String>json("$.status")).isEqualTo("BOOKED");
        assertThat(ravi.get("/api/v1/me/waitlist").<List<Object>>json("$")).isEmpty();
        // Declining keeps the place for other times, and the same time is not offered again.
        assertThat(asha.get("/api/v1/me/waitlist").<List<Object>>json("$")).hasSize(1);
        ravi.post("/api/v1/appointments/" + second + "/cancel", "{}").expectStatus(200);
        Thread.sleep(500);
        assertThat(offers(asha)).isEmpty();
    }

    @Test
    void unansweredOfferRunsOut() throws Exception {
        Browser asha = waitingPatient();
        Browser ravi = waitingPatient();
        cancelBooked();
        String offer = offerFor(asha);
        clock.advance(Duration.ofMinutes(31));
        asha = signedInAs(emailOfOffer(offer));
        asha.post("/api/v1/appointments/" + offer + "/accept-offer", null).expectProblem(422, "RULE_VIOLATED");
        waitlist.endOldOffers();
        eventually(() -> assertThat(ownerDb.sql("SELECT count(*) FROM appointment WHERE status = 'OFFERED' AND organization_id = ?")
                .param(hospital.id).query(Integer.class).single()).isOne());
        assertThat(ownerDb.sql("SELECT status FROM appointment WHERE id = ?::uuid").param(offer).query(String.class).single())
                .isEqualTo("CANCELLED");
    }

    private String emailOfOffer(String appointment) {
        return ownerDb.sql("""
                SELECT u.email FROM appointment a JOIN patient p ON p.id = a.patient_id JOIN app_user u ON u.id = p.user_id
                WHERE a.id = ?::uuid
                """).param(appointment).query(String.class).single();
    }

    @Test
    void waitlistRulesAndAccess() throws Exception {
        Browser asha = waitingPatient();
        String entry = Json.of("consultationTypeId", hospital.visitType, "dateFrom", clock.today(), "dateTo", clock.today());
        asha.post("/api/v1/waitlist", entry).expectProblem(409, "ALREADY_EXISTS");
        asha.post("/api/v1/waitlist", Json.of("consultationTypeId", hospital.visitType, "dateFrom", clock.today(),
                "dateTo", clock.today().minusDays(1))).expectProblem(422, "RULE_VIOLATED");
        String id = desk.get("/api/v1/waitlist?branchId=" + hospital.branch).<List<String>>json("$[*].id").getFirst();
        hospital.asNewPatient().delete("/api/v1/waitlist/" + id).expectProblem(404, "NOT_FOUND");
        asha.get("/api/v1/waitlist?branchId=" + hospital.branch).expectProblem(403, "ACCESS_DENIED");
        cancelBooked();
        offerFor(asha);
        asha.delete("/api/v1/waitlist/" + id).expectStatus(204);
        assertThat(offers(asha)).isEmpty();
    }

    @Test
    void patientsWhoNeverCheckInAreMarkedAfterTheAllowedTime() throws Exception {
        clock.advance(Duration.ofHours(4));
        missedVisits.markMissed();
        desk = hospital.as("RECEPTIONIST");
        assertThat(desk.get("/api/v1/appointments/" + booked).<String>json("$.status")).isEqualTo("BOOKED");
        clock.advance(Duration.ofMinutes(ownerDb.sql("SELECT no_show_after_minutes FROM department WHERE id = ?")
                .param(hospital.department).query(Integer.class).single() + 1));
        missedVisits.markMissed();
        desk = hospital.as("RECEPTIONIST");
        assertThat(desk.get("/api/v1/appointments/" + booked).<String>json("$.status")).isEqualTo("NO_SHOW");
    }
}
