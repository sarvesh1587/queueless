package com.queueless.queue;

import java.time.Duration;
import java.time.LocalTime;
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

class QueueIT extends IntegrationTest {

    private Hospital hospital;
    private UUID queue;
    private Browser desk;
    private Browser doctor;

    @BeforeEach
    void morningAtTheHospital() throws Exception {
        clock.moveToNext(LocalTime.of(10, 0));
        hospital = hospital("Queue Hospital");
        queue = hospital.addQueue(hospital.doctor, "A");
        desk = hospital.as("RECEPTIONIST");
        doctor = hospital.asDoctor();
    }

    private Browser.Result walkIn(Browser who, UUID queueId, UUID patient) throws Exception {
        return who.command("/api/v1/queues/" + queueId + "/tokens", Json.of("patientId", patient));
    }

    private String walkIn(String name) throws Exception {
        return walkIn(desk, queue, hospital.addPatient(name)).expectStatus(201).json("$.id");
    }

    private Browser.Result callNext(Browser who) throws Exception {
        return who.command("/api/v1/queues/" + queue + "/call-next", "{}");
    }

    private Browser.Result act(Browser who, String token, String action, Object... body) throws Exception {
        return who.post("/api/v1/tokens/" + token + "/" + action, Json.of(body));
    }

    private Browser.Result live(Browser who) throws Exception {
        return who.get("/api/v1/queues/" + queue + "/live").expectStatus(200);
    }

    private String booking(UUID patient, int hour, int minute) throws Exception {
        return desk.command("/api/v1/appointments", Json.of("patientId", patient, "doctorId", hospital.doctor,
                "consultationTypeId", hospital.visitType, "startsAt", clock.todayAt(hour, minute).toString()))
                .expectStatus(201).json("$.id");
    }

    @Test
    void aVisitFromTheDeskToTheEnd() throws Exception {
        String first = walkIn("Asha");
        String second = walkIn("Rohan");
        assertThat(live(desk).<List<String>>json("$.tokens[*].code")).containsExactly("A-01", "A-02");
        assertThat(live(desk).<Integer>json("$.tokens[1].position")).isEqualTo(2);
        assertThat(callNext(doctor).expectStatus(200).<String>json("$.code")).isEqualTo("A-01");
        callNext(doctor).expectProblem(409, "DOCTOR_BUSY");
        act(doctor, first, "start").expectStatus(200);
        clock.advance(Duration.ofMinutes(10));
        // The next patient may already be called while one is in the room.
        assertThat(callNext(desk).expectStatus(200).<String>json("$.id")).isEqualTo(second);
        act(doctor, second, "start").expectProblem(409, "DOCTOR_BUSY");
        act(doctor, first, "complete").expectStatus(200);
        act(doctor, second, "start").expectStatus(200);
        assertThat(live(desk).<Integer>json("$.served")).isOne();
        assertThat(doctor.get("/api/v1/doctors/me/summary").<Integer>json("$.averageMinutes")).isEqualTo(10);
        assertThat(desk.get("/api/v1/tokens/" + first + "/history").<List<String>>json("$[*].type"))
                .containsExactly("ISSUED", "CALLED", "STARTED", "COMPLETED");
        assertThat(ownerDb.sql("SELECT round(average_seconds) FROM service_time_stat WHERE doctor_id = ?")
                .param(hospital.doctor).query(Integer.class).single()).isBetween(600, 605);
    }

    @Test
    void twoThousandTokensAtOnceHaveNoGapAndNoDuplicate() throws Exception {
        int people = 2000;
        ownerDb.sql("""
                INSERT INTO patient (organization_id, patient_number, full_name)
                SELECT ?, 'L' || n, 'Person ' || n FROM generate_series(1, ?) n
                """).params(hospital.id, people).update();
        List<UUID> patients = ownerDb.sql("SELECT id FROM patient WHERE organization_id = ?").param(hospital.id)
                .query(UUID.class).list();
        String access = desk.cookie("ql_access");
        int threads = 40;
        List<List<Integer>> statuses = inParallel(threads, worker -> () -> {
            Browser tab = newBrowser();
            tab.setCookie("ql_access", access);
            return IntStream.range(0, people).filter(i -> i % threads == worker).mapToObj(i -> {
                try {
                    return walkIn(tab, queue, patients.get(i)).response().getStatus();
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            }).toList();
        });
        assertThat(statuses.stream().flatMap(List::stream)).hasSize(people).containsOnly(201);
        assertThat(ownerDb.sql("""
                SELECT count(DISTINCT number) || '/' || min(number) || '/' || max(number) || '/' || count(*)
                FROM queue_token WHERE organization_id = ?
                """).param(hospital.id).query(String.class).single()).isEqualTo("2000/1/2000/2000");
    }

    @Test
    void twoDesksCallingAtOnceNeverCallTheSamePerson() throws Exception {
        UUID pool = hospital.addQueue(null, "P");
        List<UUID> doctors = IntStream.range(0, 8)
                .mapToObj(i -> hospital.addDoctor(createUser(uniqueEmail()), hospital.department, "Dr " + i)).toList();
        for (int i = 0; i < 8; i++) {
            walkIn(desk, pool, hospital.addPatient("Person " + i)).expectStatus(201);
        }
        String access = desk.cookie("ql_access");
        List<String> called = inParallel(8, i -> () -> {
            Browser tab = newBrowser();
            tab.setCookie("ql_access", access);
            return tab.command("/api/v1/queues/" + pool + "/call-next", Json.of("doctorId", doctors.get(i)))
                    .expectStatus(200).json("$.code");
        });
        assertThat(called).doesNotHaveDuplicates().hasSize(8);
        desk.command("/api/v1/queues/" + pool + "/call-next", "{}").expectProblem(422, "RULE_VIOLATED");
    }

    @Test
    void repeatedClickCallsOnePersonOnly() throws Exception {
        walkIn("Asha");
        walkIn("Rohan");
        String key = UUID.randomUUID().toString();
        String path = "/api/v1/queues/" + queue + "/call-next";
        String first = desk.command(path, "{}", key).expectStatus(200).json("$.id");
        assertThat(desk.command(path, "{}", key).expectStatus(200).<String>json("$.id")).isEqualTo(first);
        assertThat(live(desk).<Integer>json("$.waiting")).isOne();
    }

    @Test
    void missedCallHoldAndReturnFromATest() throws Exception {
        String token = walkIn("Asha");
        act(desk, token, "skip").expectProblem(422, "INVALID_TRANSITION");
        callNext(desk).expectStatus(200);
        act(desk, token, "recall").expectStatus(200);
        act(desk, token, "skip").expectStatus(200);
        act(desk, token, "release").expectStatus(200);
        clock.advance(Duration.ofMinutes(20));
        act(desk, token, "hold", "reason", "Tea").expectStatus(200);
        clock.advance(Duration.ofMinutes(60));
        act(desk, token, "release").expectStatus(200);
        // Twenty minutes had been waited before the hold, and the hour on hold does not count.
        assertThat(ownerDb.sql("SELECT round(extract(epoch FROM ?::timestamptz - wait_starts_at) / 60) FROM queue_token WHERE id = ?::uuid")
                .params(clock.instant().toString(), token).query(Integer.class).single()).isEqualTo(20);
        callNext(doctor).expectStatus(200);
        act(doctor, token, "start").expectStatus(200);
        act(desk, token, "hold").expectProblem(403, "ACCESS_DENIED");
        act(doctor, token, "hold", "reason", "Blood test").expectStatus(200);
        act(desk, token, "release").expectStatus(200);
        assertThat(live(desk).<Boolean>json("$.tokens[0].returning")).isTrue();
        act(desk, token, "cancel").expectStatus(200);
        act(desk, token, "call").expectProblem(422, "INVALID_TRANSITION");
    }

    @Test
    void bookedVisitRunsThroughTheQueue() throws Exception {
        String appointment = booking(hospital.addPatient("Asha"), 10, 45);
        String path = "/api/v1/appointments/" + appointment;
        walkIn("Rohan");
        assertThat(desk.command(path + "/check-in", null).expectStatus(200).<String>json("$.status")).isEqualTo("CHECKED_IN");
        // Well before the booked time: a walk-in who is already waiting is still first.
        assertThat(callNext(doctor).<String>json("$.code")).isEqualTo("A-01");
        String rohan = live(desk).json("$.tokens[0].id");
        act(doctor, rohan, "start").expectStatus(200);
        act(doctor, rohan, "complete").expectStatus(200);
        clock.advance(Duration.ofMinutes(28));
        walkIn("Late walk-in");
        String asha = callNext(doctor).json("$.id");
        act(doctor, asha, "start").expectStatus(200);
        act(doctor, asha, "complete").expectStatus(200);
        assertThat(desk.get(path).<String>json("$.status")).isEqualTo("COMPLETED");
    }

    @Test
    void checkInWithoutAQueueChangesNothing() throws Exception {
        UUID other = hospital.addDoctor(createUser(uniqueEmail()), hospital.department, "Dr Kabir Sethi");
        String id = desk.command("/api/v1/appointments", Json.of("patientId", hospital.addPatient("Asha"), "doctorId",
                other, "consultationTypeId", hospital.visitType, "startsAt", clock.todayAt(11, 0).toString())).json("$.id");
        desk.command("/api/v1/appointments/" + id + "/check-in", null).expectProblem(422, "NO_QUEUE");
        assertThat(desk.get("/api/v1/appointments/" + id).<String>json("$.status")).isEqualTo("BOOKED");
        // With a shared queue in the department the same visit goes there.
        hospital.addQueue(null, "P");
        desk.command("/api/v1/appointments/" + id + "/check-in", null).expectStatus(200);
    }

    @Test
    void urgencyNeedsItsOwnPermissionAndIsRecorded() throws Exception {
        walkIn("Asha");
        String second = walkIn("Rohan");
        act(desk, second, "urgency", "urgency", "EMERGENCY").expectProblem(403, "ACCESS_DENIED");
        desk.command("/api/v1/queues/" + queue + "/tokens",
                Json.of("patientId", hospital.addPatient("Zoya"), "urgency", "URGENT")).expectProblem(403, "ACCESS_DENIED");
        act(doctor, second, "urgency", "urgency", "EMERGENCY", "reason", "Chest pain").expectStatus(200);
        assertThat(callNext(desk).<String>json("$.id")).isEqualTo(second);
        assertThat(ownerDb.sql("SELECT count(*) FROM audit_log WHERE action = 'URGENCY_SET_EMERGENCY' AND entity_id = ?::uuid")
                .param(second).query(Integer.class).single()).isOne();
    }

    @Test
    void reassignedTokenKeepsItsCode() throws Exception {
        UUID pool = hospital.addQueue(null, "P");
        String token = walkIn("Asha");
        act(desk, token, "reassign", "queueId", pool).expectStatus(200);
        assertThat(live(desk).<Integer>json("$.waiting")).isZero();
        assertThat(desk.get("/api/v1/queues/" + pool + "/live").<List<String>>json("$.tokens[*].code")).containsExactly("A-01");
        act(desk, token, "reassign", "queueId", pool).expectProblem(422, "RULE_VIOLATED");
        assertThat(walkIn(desk, queue, hospital.addPatient("Rohan")).<String>json("$.code")).isEqualTo("A-02");
    }

    @Test
    void readersShareOneForecastAndNeverSeeAnOldLine() throws Exception {
        walkIn("First");
        String second = walkIn("Second");
        assertThat(live(desk).<List<String>>json("$.tokens[*].code")).containsExactly("A-01", "A-02");
        var keys = redis.keys("forecast:*");
        assertThat(keys).hasSize(1);
        String stored = redis.opsForValue().get(keys.iterator().next());
        assertThat(stored).contains(second).doesNotContain("Second", "A-02");
        assertThat(live(doctor).<List<String>>json("$.tokens[*].code")).containsExactly("A-01", "A-02");
        assertThat(redis.keys("forecast:*")).isEqualTo(keys);

        // A change uses another key. Even a wrong entry under that key is noticed, because its people differ.
        act(desk, second, "cancel").expectStatus(200);
        long revision = live(desk).<Integer>json("$.revision");
        redis.keys("forecast:*:" + revision + ":*").forEach(key -> redis.opsForValue().set(key, stored));
        assertThat(live(desk).<List<String>>json("$.tokens[*].code")).containsExactly("A-01");
        assertThat(live(desk).<Integer>json("$.waiting")).isEqualTo(1);
    }

    @Test
    void pausedQueueWaitsAndClosedDayEndsEverything() throws Exception {
        Browser manager = hospital.as("BRANCH_MANAGER");
        String appointment = booking(hospital.addPatient("Asha"), 10, 30);
        desk.command("/api/v1/appointments/" + appointment + "/check-in", null).expectStatus(200);
        String path = "/api/v1/queues/" + queue;
        doctor.post(path + "/pause", Json.of("reason", "Tea break")).expectStatus(204);
        callNext(desk).expectProblem(422, "QUEUE_PAUSED");
        assertThat(live(desk).<Object>json("$.tokens[0].estimatedWait")).isNull();
        doctor.post(path + "/resume", null).expectStatus(204);
        doctor.post(path + "/close", null).expectProblem(403, "ACCESS_DENIED");
        manager.post(path + "/close", null).expectStatus(204);
        walkIn(desk, queue, hospital.addPatient("Late")).expectProblem(422, "QUEUE_CLOSED");
        assertThat(desk.get("/api/v1/appointments/" + appointment).<String>json("$.status")).isEqualTo("CANCELLED");
        clock.advance(Duration.ofDays(1));
        desk = hospital.as("RECEPTIONIST");
        assertThat(walkIn(desk, queue, hospital.addPatient("Tomorrow")).<String>json("$.code")).isEqualTo("A-01");
    }

    @Test
    void patientJoinsFromHomeAndSeesOnlyCodesOfOthers() throws Exception {
        walkIn("Private Name");
        Browser asha = hospital.asNewPatient();
        assertThat(asha.get("/api/v1/me/queues").<List<Integer>>json("$[*].waiting")).containsExactly(1);
        String token = asha.command("/api/v1/me/tokens", Json.of("queueId", queue)).expectStatus(201).json("$.id");
        asha.command("/api/v1/me/tokens", Json.of("queueId", queue)).expectProblem(409, "ALREADY_IN_QUEUE");
        assertThat(asha.get("/api/v1/me/tokens").<String>json("$[0].status")).isEqualTo("ON_HOLD");
        act(desk, token, "release").expectStatus(200);
        Browser.Result mine = asha.get("/api/v1/me/tokens").expectStatus(200);
        assertThat(mine.<Integer>json("$[0].peopleAhead")).isOne();
        assertThat(mine.<List<String>>json("$[0].line[*].code")).containsExactly("A-01", "A-02");
        assertThat(mine.<Integer>json("$[0].estimatedWait.toMinutes")).isGreaterThanOrEqualTo(15);
        assertThat(mine.response().getContentAsString()).doesNotContain("Private Name");
        Browser ravi = hospital.asNewPatient();
        ravi.post("/api/v1/me/tokens/" + token + "/leave", null).expectProblem(404, "NOT_FOUND");
        asha.post("/api/v1/me/tokens/" + token + "/feedback", Json.of("rating", 5)).expectProblem(422, "RULE_VIOLATED");
        asha.post("/api/v1/me/tokens/" + token + "/leave", null).expectStatus(204);
        assertThat(asha.get("/api/v1/me/visits").<String>json("$[0].status")).isEqualTo("CANCELLED");
    }

    @Test
    void completedVisitCanBeRatedOnce() throws Exception {
        Browser asha = hospital.asNewPatient();
        String token = asha.command("/api/v1/me/tokens", Json.of("queueId", queue)).json("$.id");
        act(desk, token, "release").expectStatus(200);
        callNext(doctor).expectStatus(200);
        act(doctor, token, "start").expectStatus(200);
        act(doctor, token, "complete").expectStatus(200);
        String path = "/api/v1/me/tokens/" + token + "/feedback";
        asha.post(path, Json.of("rating", 6)).expectProblem(400, "VALIDATION_FAILED");
        asha.post(path, Json.of("rating", 4, "comment", "Kind doctor")).expectStatus(204);
        asha.post(path, Json.of("rating", 1)).expectProblem(422, "RULE_VIOLATED");
        assertThat(asha.get("/api/v1/me/visits").<Integer>json("$[0].rating")).isEqualTo(4);
    }

    @Test
    void doctorsSeeOnlyTheirOwnLines() throws Exception {
        UUID otherUser = createUser(uniqueEmail());
        UUID other = hospital.addDoctor(otherUser, hospital.department, "Dr Kabir Sethi");
        UUID theirs = hospital.addQueue(other, "K");
        String token = walkIn(desk, theirs, hospital.addPatient("Zoya")).json("$.id");
        doctor.get("/api/v1/queues/" + theirs + "/live").expectProblem(404, "NOT_FOUND");
        act(doctor, token, "call").expectProblem(404, "NOT_FOUND");
        assertThat(doctor.get("/api/v1/queues").<List<String>>json("$[*].code")).containsExactly("A");
        assertThat(desk.get("/api/v1/queues/live?branchId=" + hospital.branch).<List<String>>json("$[*].code"))
                .containsExactlyInAnyOrder("A", "K");
    }

    @Test
    void waitingRoomScreenShowsCodesAndNeverNames() throws Exception {
        Browser manager = hospital.as("BRANCH_MANAGER");
        manager.post("/api/v1/counters", Json.of("branchId", hospital.branch, "name", "Room 4", "currentDoctorId",
                hospital.doctor)).expectStatus(201);
        String key = manager.post("/api/v1/displays",
                Json.of("branchId", hospital.branch, "name", "Lobby", "queueIds", List.of())).expectStatus(201).json("$.key");
        manager.post("/api/v1/announcements", Json.of("branchId", hospital.branch, "message", "Pharmacy closes at 6",
                "minutes", 60)).expectStatus(204);
        walkIn("Private Name");
        walkIn("Other Name");
        callNext(desk).expectStatus(200);
        Browser screen = newBrowser();
        Browser.Result board = screen.get("/api/v1/public/displays/" + key).expectStatus(200);
        assertThat(board.<String>json("$.lanes[0].now[0].code")).isEqualTo("A-01");
        assertThat(board.<String>json("$.lanes[0].now[0].room")).isEqualTo("Room 4");
        assertThat(board.<List<String>>json("$.lanes[0].next")).containsExactly("A-02");
        assertThat(board.<List<String>>json("$.announcements")).containsExactly("Pharmacy closes at 6");
        assertThat(board.response().getContentAsString()).doesNotContain("Private", "Other");
        assertThat(board.<List<String>>json("$.lanes[0].recent")).isEmpty();
        String first = live(desk).json("$.tokens[0].id");
        act(doctor, first, "start").expectStatus(200);
        act(doctor, first, "complete").expectStatus(200);
        assertThat(screen.get("/api/v1/public/displays/" + key).<List<String>>json("$.lanes[0].recent"))
                .containsExactly("A-01");
        screen.get("/api/v1/public/displays/" + key + "x").expectProblem(404, "NOT_FOUND");
        screen.get("/api/v1/public/displays/garbage").expectProblem(404, "NOT_FOUND");
        String id = manager.get("/api/v1/displays").json("$[0].id");
        manager.delete("/api/v1/displays/" + id).expectStatus(204);
        screen.get("/api/v1/public/displays/" + key).expectProblem(404, "NOT_FOUND");
    }

    @Test
    void administratorSetsUpQueuesAndRules() throws Exception {
        Browser admin = hospital.as("HOSPITAL_ADMIN");
        admin.post("/api/v1/queues", Json.of("departmentId", hospital.department, "doctorId", hospital.doctor, "name",
                "Second", "code", "B", "allowsRemoteJoin", false)).expectProblem(409, "ALREADY_EXISTS");
        String id = admin.post("/api/v1/queues", Json.of("departmentId", hospital.department, "name", "Shared", "code",
                "S", "allowsRemoteJoin", false)).expectStatus(201).json("$.id");
        String path = "/api/v1/queues/" + id + "/policy";
        assertThat(admin.get(path).<Integer>json("$.streakLimit")).isEqualTo(3);
        String rules = admin.get(path).response().getContentAsString();
        admin.put(path, rules.replace("\"streakLimit\":3", "\"streakLimit\":5")).expectStatus(200);
        admin.put(path, rules).expectProblem(409, "STALE_VERSION");
        desk.put(path, rules).expectProblem(403, "ACCESS_DENIED");
        walkIn("Asha");
        admin.patch("/api/v1/queues/" + queue, Json.of("name", "Old", "allowsRemoteJoin", false, "active", false,
                "version", 0)).expectProblem(422, "RULE_VIOLATED");
    }
}
