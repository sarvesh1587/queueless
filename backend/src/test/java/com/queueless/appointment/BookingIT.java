package com.queueless.appointment;

import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.queueless.support.Browser;
import com.queueless.support.Hospital;
import com.queueless.support.IntegrationTest;
import com.queueless.support.Json;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookingIT extends IntegrationTest {

    private Hospital hospital;

    @BeforeEach
    void morningAtTheHospital() {
        clock.moveToNext(LocalTime.of(10, 2));
        hospital = hospital("Booking Hospital");
    }

    private String booking(UUID patient, int hour, int minute) {
        return Json.of("patientId", patient, "doctorId", hospital.doctor, "consultationTypeId", hospital.visitType,
                "startsAt", clock.todayAt(hour, minute).toString());
    }

    private String slots() {
        return "/api/v1/slots?doctorId=" + hospital.doctor + "&consultationTypeId=" + hospital.visitType
                + "&date=" + clock.today();
    }

    @Test
    void slotsShowOnlyFreeTimesFromNowOn() throws Exception {
        Browser desk = hospital.as("RECEPTIONIST");
        List<String> before = desk.get(slots()).expectStatus(200).json("$[*].start");
        assertThat(before.getFirst()).isEqualTo(clock.todayAt(10, 15).toString());
        assertThat(before.getLast()).isEqualTo(clock.todayAt(16, 45).toString());
        desk.command("/api/v1/appointments", booking(hospital.addPatient("Rohan"), 10, 15)).expectStatus(201);
        assertThat(desk.get(slots()).<List<String>>json("$[*].start")).hasSize(before.size() - 1)
                .doesNotContain(clock.todayAt(10, 15).toString());
    }

    @Test
    void fiftyPeopleBookingOneSlotGiveExactlyOneAppointment() throws Exception {
        Browser desk = hospital.as("RECEPTIONIST");
        desk.get("/api/v1/me").expectStatus(200);
        String access = desk.cookie("ql_access");
        List<UUID> people = IntStream.range(0, 50).mapToObj(i -> hospital.addPatient("Person " + i)).toList();
        List<Integer> statuses = inParallel(50, i -> () -> {
            Browser tab = newBrowser();
            tab.setCookie("ql_access", access);
            return tab.command("/api/v1/appointments", booking(people.get(i), 11, 0)).response().getStatus();
        });
        assertThat(statuses).containsOnlyOnce(201);
        assertThat(Collections.frequency(statuses, 409)).isEqualTo(49);
        assertThat(ownerDb.sql("SELECT count(*) FROM appointment WHERE doctor_id = ?").param(hospital.doctor)
                .query(Integer.class).single()).isOne();
    }

    @Test
    void databaseRefusesADoubleBookingEvenWithoutTheApplication() {
        String insert = """
                INSERT INTO appointment (organization_id, branch_id, department_id, doctor_id, patient_id,
                                         consultation_type_id, starts_at, ends_at, status)
                VALUES (?, ?, ?, ?, ?, ?, '2027-02-01 10:00+00'::timestamptz + ? * interval '1 minute',
                        '2027-02-01 10:15+00'::timestamptz + ? * interval '1 minute', 'BOOKED')""";
        for (int shift : new int[] {0, 15}) {
            ownerDb.sql(insert).params(hospital.id, hospital.branch, hospital.department, hospital.doctor,
                    hospital.addPatient("Fits"), hospital.visitType, shift, shift).update();
        }
        assertThatThrownBy(() -> ownerDb.sql(insert).params(hospital.id, hospital.branch,
                hospital.department, hospital.doctor, hospital.addPatient("Clash"), hospital.visitType, 10, 10).update())
                .hasMessageContaining("appointment_doctor_free");
    }

    @Test
    void onePersonCannotBeInTwoPlacesAtOnce() throws Exception {
        UUID other = hospital.addDoctor(createUser(uniqueEmail()), hospital.department, "Dr Kabir Sethi");
        UUID patient = hospital.addPatient("Rohan");
        Browser desk = hospital.as("RECEPTIONIST");
        desk.command("/api/v1/appointments", booking(patient, 11, 0)).expectStatus(201);
        desk.command("/api/v1/appointments", Json.of("patientId", patient, "doctorId", other, "consultationTypeId",
                hospital.visitType, "startsAt", clock.todayAt(11, 0).toString())).expectProblem(409, "PATIENT_TIME_CONFLICT");
    }

    @Test
    void repeatedRequestReturnsTheFirstAnswer() throws Exception {
        Browser desk = hospital.as("RECEPTIONIST");
        UUID patient = hospital.addPatient("Rohan");
        String key = UUID.randomUUID().toString();
        String first = desk.command("/api/v1/appointments", booking(patient, 12, 0), key).expectStatus(201).json("$.id");
        assertThat(desk.command("/api/v1/appointments", booking(patient, 12, 0), key).expectStatus(201).<String>json("$.id"))
                .isEqualTo(first);
        desk.command("/api/v1/appointments", booking(patient, 13, 0), key).expectProblem(422, "IDEMPOTENCY_KEY_REUSED");
        desk.post("/api/v1/appointments", booking(patient, 13, 0)).expectStatus(400);
    }

    @Test
    void timesOutsideTheScheduleAreRefused() throws Exception {
        Browser desk = hospital.as("RECEPTIONIST");
        UUID patient = hospital.addPatient("Rohan");
        for (int[] time : new int[][] {{8, 30}, {16, 50}, {18, 0}, {9, 30}}) {
            desk.command("/api/v1/appointments", booking(patient, time[0], time[1])).expectProblem(409, "SLOT_UNAVAILABLE");
        }
    }

    @Test
    void failedRescheduleKeepsTheOldTime() throws Exception {
        Browser desk = hospital.as("RECEPTIONIST");
        String id = desk.command("/api/v1/appointments", booking(hospital.addPatient("Rohan"), 11, 0)).json("$.id");
        desk.command("/api/v1/appointments", booking(hospital.addPatient("Sunita"), 12, 0)).expectStatus(201);
        String path = "/api/v1/appointments/" + id;
        desk.command(path + "/reschedule", Json.of("startsAt", clock.todayAt(12, 0).toString()))
                .expectProblem(409, "SLOT_UNAVAILABLE");
        assertThat(desk.get(path).<String>json("$.status")).isEqualTo("BOOKED");
        // Overlaps its own old time, which is given up in the same step.
        var moved = desk.command(path + "/reschedule", Json.of("startsAt", clock.todayAt(11, 5).toString()));
        assertThat(moved.expectStatus(200).<String>json("$.status")).isEqualTo("BOOKED");
        assertThat(desk.get(path).<String>json("$.status")).isEqualTo("RESCHEDULED");
        desk.post(path + "/cancel", "{}").expectProblem(422, "RULE_VIOLATED");
    }

    @Test
    void patientsBookForThemselvesAndSeeOnlyTheirOwn() throws Exception {
        Browser asha = hospital.asNewPatient();
        Browser ravi = hospital.asNewPatient();
        UUID someoneElse = hospital.addPatient("Someone Else");
        String id = asha.command("/api/v1/appointments", booking(someoneElse, 11, 0)).expectStatus(201).json("$.id");
        assertThat(asha.get("/api/v1/me/appointments").<List<String>>json("$[*].id")).containsExactly(id);
        assertThat(ravi.get("/api/v1/me/appointments").<List<String>>json("$[*].id")).isEmpty();
        ravi.get("/api/v1/appointments/" + id).expectProblem(404, "NOT_FOUND");
        ravi.post("/api/v1/appointments/" + id + "/cancel", "{}").expectProblem(404, "NOT_FOUND");
        asha.command("/api/v1/appointments/" + id + "/check-in", null).expectProblem(403, "ACCESS_DENIED");
        assertThat(asha.post("/api/v1/appointments/" + id + "/confirm", null).<String>json("$.status")).isEqualTo("CONFIRMED");
        assertThat(asha.post("/api/v1/appointments/" + id + "/cancel", "{}").<String>json("$.status")).isEqualTo("CANCELLED");
    }

    @Test
    void doctorSeesOnlyOwnAppointmentsAndTimeOffFlagsThem() throws Exception {
        UUID otherUser = createUser(uniqueEmail());
        UUID other = hospital.addDoctor(otherUser, hospital.department, "Dr Kabir Sethi");
        Browser desk = hospital.as("RECEPTIONIST");
        String mine = desk.command("/api/v1/appointments", booking(hospital.addPatient("Rohan"), 11, 0)).json("$.id");
        String theirs = desk.command("/api/v1/appointments", Json.of("patientId", hospital.addPatient("Sunita"),
                "doctorId", other, "consultationTypeId", hospital.visitType, "startsAt",
                clock.todayAt(11, 0).toString())).json("$.id");
        String day = "/api/v1/appointments?branchId=" + hospital.branch + "&date=" + clock.today();
        Browser doctor = hospital.asDoctor();
        assertThat(doctor.get(day).<List<String>>json("$[*].id")).containsExactly(mine);
        doctor.get("/api/v1/appointments/" + theirs).expectStatus(404);
        assertThat(desk.get(day).<List<String>>json("$[*].id")).containsExactlyInAnyOrder(mine, theirs);

        String absence = Json.of("startsAt", clock.todayAt(10, 30).toString(), "endsAt", clock.todayAt(12, 0).toString());
        doctor.post("/api/v1/doctors/" + other + "/time-off", absence).expectProblem(403, "ACCESS_DENIED");
        doctor.post("/api/v1/doctors/" + hospital.doctor + "/time-off", absence).expectStatus(201);
        assertThat(desk.get("/api/v1/appointments/" + mine).<Boolean>json("$.doctorAway")).isTrue();
        assertThat(desk.get(slots()).<List<String>>json("$[*].start"))
                .startsWith(clock.todayAt(10, 15).toString(), clock.todayAt(12, 0).toString());
    }
}
