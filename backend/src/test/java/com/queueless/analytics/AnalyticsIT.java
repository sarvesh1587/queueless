package com.queueless.analytics;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.queueless.support.Browser;
import com.queueless.support.Hospital;
import com.queueless.support.IntegrationTest;
import com.queueless.support.Json;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AnalyticsIT extends IntegrationTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 7);
    private Hospital hospital;
    private UUID queue;

    /** Ten people come every five minutes from 9:00. Each visit takes ten minutes, so the line grows steadily. */
    @BeforeEach
    void oneMeasuredDay() {
        hospital = hospital("Report Hospital");
        queue = hospital.addQueue(hospital.doctor, "A");
        UUID day = ownerDb.sql("INSERT INTO queue_day (organization_id, queue_id, service_date) VALUES (?, ?, ?) RETURNING id")
                .params(hospital.id, queue, DAY).query(UUID.class).single();
        for (int i = 0; i < 10; i++) {
            ownerDb.sql("""
                    INSERT INTO queue_token (organization_id, issued_queue_day_id, queue_day_id, service_date, number, code,
                        lane, status, patient_id, serving_doctor_id, wait_starts_at, queued_at, first_called_at,
                        completed_at, service_seconds)
                    SELECT :org, :day, :day, :date, :n, 'A-' || :n, 'WALK_IN', 'COMPLETED', :patient, :doctor, base + :n * interval '5 min',
                           base + :n * interval '5 min', base + :n * interval '10 min', base + (:n + 1) * interval '10 min', 600
                    FROM (SELECT '2026-12-07 09:00+05:30'::timestamptz - interval '5 min' AS base) b
                    """).param("org", hospital.id).param("day", day).param("date", DAY).param("n", i + 1)
                    .param("patient", hospital.addPatient("Person " + i)).param("doctor", hospital.doctor).update();
        }
    }

    private String period(String path) {
        return "/api/v1/analytics/" + path + "?from=" + DAY.minusDays(1) + "&to=" + DAY.plusDays(1);
    }

    @Test
    void reportMatchesWhatHappened() throws Exception {
        Browser.Result report = hospital.as("HOSPITAL_ADMIN").get(period("report")).expectStatus(200);
        assertThat(report.<Integer>json("$.summary.served")).isEqualTo(10);
        // Waits are 5, 10, ... 50 minutes.
        assertThat(report.<Double>json("$.summary.averageWait")).isEqualTo(27.5);
        assertThat(report.<Double>json("$.summary.longWait")).isEqualTo(45.5);
        assertThat(report.<Double>json("$.summary.averageVisit")).isEqualTo(10.0);
        assertThat(report.<List<Integer>>json("$.days[*].issued")).containsExactly(0, 10, 0);
        assertThat(report.<List<Integer>>json("$.hours[*].hour")).containsExactly(9);
        assertThat(report.<String>json("$.doctors[0].name")).isEqualTo("Dr Meera Iyer");
    }

    @Test
    void exportNeverContainsAFormula() throws Exception {
        ownerDb.sql("UPDATE doctor SET display_name = '=HYPERLINK(\"http://evil\")' WHERE id = ?").param(hospital.doctor).update();
        Browser.Result csv = hospital.as("HOSPITAL_ADMIN").get(period("report.csv")).expectStatus(200);
        assertThat(csv.response().getContentAsString()).contains("2026-12-07,10,10,0,27.5\r\n")
                .contains("\"'=HYPERLINK(\"\"http://evil\"\")\",10,0");
        assertThat(csv.response().getHeader("Content-Disposition")).contains("queueless-2026-12-06-to-2026-12-08.csv");
    }

    @Test
    void managersSeeOnlyTheirBranchAndOthersNothing() throws Exception {
        UUID elsewhere = createBranch(hospital.id, "EAST");
        Browser manager = hospital.as("BRANCH_MANAGER");
        manager.get(period("report") + "&branchId=" + elsewhere).expectProblem(404, "NOT_FOUND");
        assertThat(manager.get(period("report")).<Integer>json("$.summary.served")).isEqualTo(10);
        assertThat(hospital.as("HOSPITAL_ADMIN").get(period("report") + "&branchId=" + elsewhere)
                .<Integer>json("$.summary.served")).isZero();
        assertThat(hospital("Rival").as("HOSPITAL_ADMIN").get(period("report")).<Integer>json("$.summary.served")).isZero();
        hospital.as("RECEPTIONIST").get(period("report")).expectProblem(403, "ACCESS_DENIED");
    }

    @Test
    void simulationShowsWhatASecondDoctorWouldChange() throws Exception {
        Browser manager = hospital.as("BRANCH_MANAGER");
        Browser.Result result = manager.post("/api/v1/simulations", Json.of("queueId", queue, "date", DAY, "doctors", 2,
                "visitChangePercent", 0, "arrivalChangePercent", 0, "openingChangeMinutes", 0)).expectStatus(200);
        assertThat(result.<Double>json("$.measuredWait")).isEqualTo(27.5);
        // The model reproduces the real day, and two doctors keep up with one arrival every five minutes.
        assertThat(result.<Double>json("$.asItWas.averageWait")).isEqualTo(27.5);
        assertThat(result.<Double>json("$.changed.averageWait")).isLessThan(6);
        assertThat(manager.post("/api/v1/simulations", Json.of("queueId", queue, "date", DAY, "doctors", 1,
                "visitChangePercent", 0, "arrivalChangePercent", 50, "openingChangeMinutes", 0)).<Integer>json("$.changed.people")).isEqualTo(15);
        assertThat(manager.post("/api/v1/simulations", Json.of("queueId", queue, "date", DAY, "doctors", 1,
                "visitChangePercent", 0, "arrivalChangePercent", -50, "openingChangeMinutes", 0)).<Integer>json("$.changed.people")).isEqualTo(5);
        assertThat(manager.get("/api/v1/simulations").<List<Object>>json("$")).hasSize(3);
        manager.post("/api/v1/simulations", Json.of("queueId", queue, "date", DAY.plusDays(1), "doctors", 1,
                "visitChangePercent", 0, "arrivalChangePercent", 0, "openingChangeMinutes", 0)).expectProblem(422, "RULE_VIOLATED");
    }

    @Test
    void simulationShowsWhatAnEarlierStartWouldChange() throws Exception {
        // The first person is called at 9:05. Starting ten minutes earlier takes ten minutes off every wait that long.
        Browser.Result result = hospital.as("BRANCH_MANAGER").post("/api/v1/simulations", Json.of("queueId", queue, "date",
                DAY, "doctors", 1, "visitChangePercent", 0, "arrivalChangePercent", 0, "openingChangeMinutes", -10));
        assertThat(result.<Double>json("$.changed.averageWait")).isEqualTo(22.5);
    }

    @Test
    void busyTimeIsMeasuredAgainstScheduledHours() throws Exception {
        ownerDb.sql("DELETE FROM doctor_schedule WHERE doctor_id = ?").param(hospital.doctor).update();
        ownerDb.sql("INSERT INTO doctor_schedule (organization_id, doctor_id, weekday, starts, ends) VALUES (?, ?, 1, '09:00', '14:00')")
                .params(hospital.id, hospital.doctor).update();
        Browser admin = hospital.as("HOSPITAL_ADMIN");
        // 100 minutes with patients in 300 scheduled minutes.
        assertThat(admin.get(period("report")).<Integer>json("$.summary.busyPercent")).isEqualTo(33);
        assertThat(admin.get(period("report")).<Integer>json("$.doctors[0].busyPercent")).isEqualTo(33);
        ownerDb.sql("""
                INSERT INTO doctor_time_off (organization_id, doctor_id, starts_at, ends_at)
                VALUES (?, ?, '2026-12-07 12:20+05:30', '2026-12-07 18:00+05:30')
                """).params(hospital.id, hospital.doctor).update();
        assertThat(admin.get(period("report")).<Integer>json("$.summary.busyPercent")).isEqualTo(50);
    }

    @Test
    void reportCanBeLimitedToADepartmentOrDoctor() throws Exception {
        Browser admin = hospital.as("HOSPITAL_ADMIN");
        for (String filter : List.of("&departmentId=" + hospital.department, "&doctorId=" + hospital.doctor)) {
            assertThat(admin.get(period("report") + filter).<Integer>json("$.summary.served")).isEqualTo(10);
        }
        for (String filter : List.of("departmentId", "doctorId")) {
            assertThat(admin.get(period("report") + "&" + filter + "=" + UUID.randomUUID())
                    .<Integer>json("$.summary.served")).isZero();
        }
    }

    @Test
    void platformAdministratorSeesTotalsOnly() throws Exception {
        String email = uniqueEmail();
        assignRole(createUser(email), "SUPER_ADMIN", null, null);
        Browser.Result usage = signedInAs(email).get("/api/v1/platform/usage").expectStatus(200);
        assertThat(usage.<List<Integer>>json("$[?(@.organizationId=='" + hospital.id + "')].patients")).containsExactly(10);
        assertThat(usage.response().getContentAsString()).doesNotContain("Person");
        hospital.as("HOSPITAL_ADMIN").get("/api/v1/platform/usage").expectProblem(403, "ACCESS_DENIED");
    }
}
