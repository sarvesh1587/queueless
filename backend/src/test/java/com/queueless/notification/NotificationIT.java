package com.queueless.notification;

import java.time.Duration;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import com.queueless.appointment.application.AppointmentNotices;
import com.queueless.queue.application.QueueAlerts;
import com.queueless.support.Browser;
import com.queueless.support.Hospital;
import com.queueless.support.IntegrationTest;
import com.queueless.support.Json;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationIT extends IntegrationTest {

    private static final String INBOX = "/api/v1/me/notifications";

    @Autowired
    private QueueAlerts alerts;
    @Autowired
    private AppointmentNotices notices;
    private Hospital hospital;
    private UUID queue;
    private Browser desk;

    @BeforeEach
    void morningAtTheHospital() throws Exception {
        clock.moveToNext(LocalTime.of(10, 0));
        hospital = hospital("Message Hospital");
        queue = hospital.addQueue(hospital.doctor, "A");
        desk = hospital.as("RECEPTIONIST");
    }

    private void expectMessages(Browser who, String... types) throws Exception {
        eventually(() -> assertThat(who.get(INBOX).<List<String>>json("$.items[*].type"))
                .containsExactlyInAnyOrder(types));
    }

    private List<String> deliveries(String type) {
        return ownerDb.sql("""
                SELECT d.channel || ':' || d.status FROM notification_delivery d JOIN notification n ON n.id = d.notification_id
                WHERE n.organization_id = ? AND n.type = ? ORDER BY 1
                """).params(hospital.id, type).query(String.class).list();
    }

    @Test
    void patientIsToldWhenItIsAlmostTheirTurnAndWhenItIs() throws Exception {
        Browser asha = hospital.asNewPatient();
        String token = asha.command("/api/v1/me/tokens", Json.of("queueId", queue)).expectStatus(201).json("$.id");
        desk.post("/api/v1/tokens/" + token + "/release", null).expectStatus(200);
        clock.advance(Duration.ofMinutes(5));
        desk.command("/api/v1/queues/" + queue + "/tokens", Json.of("patientId", hospital.addPatient("Rohan")))
                .expectStatus(201);
        expectMessages(asha, "TOKEN_APPROACHING");
        desk.command("/api/v1/queues/" + queue + "/call-next", "{}").expectStatus(200);
        expectMessages(asha, "TOKEN_APPROACHING", "TOKEN_CALLED");
        assertThat(asha.get(INBOX).<Integer>json("$.unread")).isEqualTo(2);
        asha.post(INBOX + "/read", null).expectStatus(204);
        assertThat(asha.get(INBOX).<Integer>json("$.unread")).isZero();
        // The estimate shown first is kept, to compare it with what happened.
        assertThat(ownerDb.sql("SELECT first_eta_at IS NOT NULL FROM queue_token WHERE id = ?::uuid").param(token)
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    void waitingPatientsAreToldWhenTheirQueueIsPaused() throws Exception {
        Browser asha = hospital.asNewPatient();
        String token = asha.command("/api/v1/me/tokens", Json.of("queueId", queue)).expectStatus(201).json("$.id");
        desk.post("/api/v1/tokens/" + token + "/release", null).expectStatus(200);
        hospital.asDoctor().post("/api/v1/queues/" + queue + "/pause", Json.of("reason", "Private reason")).expectStatus(204);
        expectMessages(asha, "QUEUE_DELAYED");
        assertThat(asha.get(INBOX).response().getContentAsString()).doesNotContain("Private reason");
    }

    @Test
    void statusSaysCapturedWhenNothingWasReallySent() throws Exception {
        String token = desk.command("/api/v1/queues/" + queue + "/tokens",
                Json.of("patientId", hospital.addPatient("Rohan"))).json("$.id");
        desk.post("/api/v1/tokens/" + token + "/call", "{}").expectStatus(200);
        // A walk-in has a phone number and no account.
        eventually(() -> assertThat(deliveries("TOKEN_CALLED")).containsExactly("SMS:CAPTURED"));
        assertThat(emailTo("+919800000001", "Token A-01: please go to the reception desk")).contains("QueueLess: It is your turn");
    }

    @Test
    void appointmentNewsAndOneReminder() throws Exception {
        Browser asha = hospital.asNewPatient();
        String start = clock.todayAt(12, 0).plus(Duration.ofDays(3)).toString();
        String id = asha.command("/api/v1/appointments", Json.of("doctorId", hospital.doctor, "consultationTypeId",
                hospital.visitType, "startsAt", start)).expectStatus(201).json("$.id");
        expectMessages(asha, "APPOINTMENT_BOOKED");
        notices.remind();
        clock.advance(Duration.ofDays(2).plusHours(12));
        notices.remind();
        notices.remind();
        Browser later = signedInAs(emailOf(asha));
        expectMessages(later, "APPOINTMENT_BOOKED", "APPOINTMENT_REMINDER");
        Browser admin = hospital.as("HOSPITAL_ADMIN");
        admin.post("/api/v1/doctors/" + hospital.doctor + "/time-off", Json.of("startsAt", clock.instant().toString(),
                "endsAt", clock.instant().plus(Duration.ofDays(2)).toString())).expectStatus(201);
        later.post("/api/v1/appointments/" + id + "/cancel", "{}").expectStatus(200);
        expectMessages(later, "APPOINTMENT_BOOKED", "APPOINTMENT_REMINDER", "DOCTOR_AWAY", "APPOINTMENT_CANCELLED");
        eventually(() -> assertThat(deliveries("APPOINTMENT_CANCELLED")).containsExactly("EMAIL:CAPTURED", "IN_APP:SENT"));
    }

    private String emailOf(Browser browser) throws Exception {
        return browser.get("/api/v1/me").json("$.email");
    }

    @Test
    void staffAreAlertedOnceAboutAnUrgentPatientWhoWaitsTooLong() throws Exception {
        String token = desk.command("/api/v1/queues/" + queue + "/tokens",
                Json.of("patientId", hospital.addPatient("Rohan"))).json("$.id");
        hospital.asDoctor().post("/api/v1/tokens/" + token + "/urgency", Json.of("urgency", "URGENT")).expectStatus(200);
        alerts.alertAboutUrgentPatients();
        clock.advance(Duration.ofMinutes(25));
        desk = signedInAs(emailOf(desk));
        alerts.alertAboutUrgentPatients();
        alerts.alertAboutUrgentPatients();
        expectMessages(desk, "URGENT_WAITING");
        assertThat(desk.get(INBOX).<String>json("$.items[0].body")).startsWith("Token A-01 in Queue A has waited 25");
    }

    @Test
    void forgottenDaysAreClosed() throws Exception {
        desk.command("/api/v1/queues/" + queue + "/tokens", Json.of("patientId", hospital.addPatient("Rohan")))
                .expectStatus(201);
        clock.advance(Duration.ofDays(2));
        alerts.closeForgottenDays();
        assertThat(ownerDb.sql("SELECT status || ':' || end_reason FROM queue_token WHERE organization_id = ?")
                .param(hospital.id).query(String.class).single()).isEqualTo("CANCELLED:DAY_CLOSED");
    }
}
