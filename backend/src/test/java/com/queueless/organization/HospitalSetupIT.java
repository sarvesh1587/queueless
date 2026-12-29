package com.queueless.organization;

import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.queueless.support.Browser;
import com.queueless.support.Hospital;
import com.queueless.support.IntegrationTest;
import com.queueless.support.Json;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HospitalSetupIT extends IntegrationTest {

    private Browser superAdmin() throws Exception {
        String email = uniqueEmail();
        assignRole(createUser(email), "SUPER_ADMIN", null, null);
        return signedInAs(email);
    }

    private Browser acceptInvitation(String email) throws Exception {
        Matcher link = Pattern.compile("reset-password#token=(\\S+)").matcher(emailTo(email, "added you to QueueLess"));
        assertThat(link.find()).isTrue();
        newBrowser().post("/api/v1/auth/password/reset", Json.of("token", link.group(1), "password", PASSWORD))
                .expectStatus(204);
        return signedInAs(email);
    }

    @Test
    void hospitalGoesFromApplicationToTakingBookingsThroughTheApiAlone() throws Exception {
        String email = uniqueEmail();
        String name = "Lakeside Clinic " + UUID.randomUUID();
        newBrowser().post("/api/v1/organizations/applications", Json.of("hospitalName", name, "contactName", "Ravi Shah",
                "email", email)).expectStatus(202);
        Browser platform = superAdmin();
        var pending = platform.get("/api/v1/platform/organizations?status=PENDING&size=100").expectStatus(200);
        String id = pending.<List<String>>json("$.items[?(@.name == '" + name + "')].id").getFirst();
        platform.patch("/api/v1/platform/organizations/" + id + "/status", Json.of("status", "ACTIVE", "version", 0))
                .expectStatus(200);

        Browser admin = acceptInvitation(email);
        String branch = admin.post("/api/v1/branches", Json.of("name", "Main", "code", "MAIN", "timezone", "Asia/Kolkata"))
                .expectStatus(201).json("$.id");
        assertThat(admin.get("/api/v1/branches/" + branch + "/hours").<List<?>>json("$.days")).hasSize(6);
        String department = admin.post("/api/v1/departments", Json.of("branchId", branch, "name", "General Medicine",
                "code", "GEN", "noShowAfterMinutes", 30)).expectStatus(201).json("$.id");
        admin.post("/api/v1/consultation-types", Json.of("departmentId", department, "name", "New patient",
                "durationMinutes", 20)).expectStatus(201);
        String doctorEmail = uniqueEmail();
        String doctor = admin.post("/api/v1/doctors", Json.of("email", doctorEmail, "fullName", "Meera Iyer",
                "departmentId", department, "displayName", "Dr Meera Iyer")).expectStatus(201).json("$.id");
        admin.put("/api/v1/doctors/" + doctor + "/schedule", """
                {"shifts":[{"weekday":1,"starts":"09:00","ends":"13:00","walkInShare":20}]}""").expectStatus(200);

        assertThat(acceptInvitation(doctorEmail).get("/api/v1/me").<String>json("$.contexts[0].role")).isEqualTo("DOCTOR");
        String slug = pending.<List<String>>json("$.items[?(@.name == '" + name + "')].slug").getFirst();
        var directory = newBrowser().get("/api/v1/directory/organizations/" + slug).expectStatus(200);
        assertThat(directory.<String>json("$.branches[0].departments[0].doctors[0].name")).isEqualTo("Dr Meera Iyer");
        assertThat(directory.response().getContentAsString()).doesNotContain(doctorEmail);
        assertThat(admin.get("/api/v1/audit-logs").<List<String>>json("$.items[*].action"))
                .contains("BRANCH_CREATED", "DOCTOR_ADDED", "DOCTOR_SCHEDULE_CHANGED");
    }

    @Test
    void closedApplicationsAreRefused() throws Exception {
        Browser platform = superAdmin();
        var settings = platform.get("/api/v1/platform/settings");
        int version = settings.json("$.version");
        String change = Json.of("applicationsOpen", false, "bookingHorizonDays", 60, "reminderLeadHours", 24,
                "offerMinutes", 30, "version", version);
        platform.put("/api/v1/platform/settings", change).expectStatus(200);
        try {
            newBrowser().post("/api/v1/organizations/applications", Json.of("hospitalName", "Too Late",
                    "contactName", "Ravi Shah", "email", uniqueEmail())).expectProblem(422, "APPLICATIONS_CLOSED");
            platform.put("/api/v1/platform/settings", change).expectProblem(409, "STALE_VERSION");
        } finally {
            ownerDb.sql("UPDATE platform_settings SET applications_open = true").update();
        }
    }

    @Test
    void branchManagerManagesOnlyOwnReceptionists() throws Exception {
        Hospital hospital = hospital("Staff Hospital");
        UUID otherBranch = createBranch(hospital.id, "TWO");
        Browser manager = hospital.as("BRANCH_MANAGER");
        String added = manager.post("/api/v1/staff", Json.of("email", uniqueEmail(), "fullName", "Desk Person",
                "role", "RECEPTIONIST", "branchId", hospital.branch, "canSetUrgency", false)).expectStatus(201).json("$.id");
        manager.post("/api/v1/staff", Json.of("email", uniqueEmail(), "fullName", "Desk Person", "role", "RECEPTIONIST",
                "branchId", otherBranch, "canSetUrgency", false)).expectProblem(403, "ACCESS_DENIED");
        manager.post("/api/v1/staff", Json.of("email", uniqueEmail(), "fullName", "New Boss", "role", "HOSPITAL_ADMIN",
                "canSetUrgency", false)).expectProblem(403, "ACCESS_DENIED");
        manager.delete("/api/v1/staff/" + added).expectStatus(204);
    }

    @Test
    void removedStaffLoseAccessOnTheirNextRequest() throws Exception {
        Hospital hospital = hospital("Leaving Hospital");
        String email = uniqueEmail();
        UUID assignment = assignRole(createUser(email), "RECEPTIONIST", hospital.id, hospital.branch);
        Browser receptionist = signedInAs(email);
        receptionist.get("/api/v1/departments").expectStatus(200);
        hospital.as("HOSPITAL_ADMIN").delete("/api/v1/staff/" + assignment).expectStatus(204);
        receptionist.get("/api/v1/departments").expectProblem(403, "ACCESS_DENIED");
    }

    @Test
    void urgencyRightBelongsToThePersonNotTheRole() throws Exception {
        Hospital hospital = hospital("Urgency Hospital");
        String email = uniqueEmail();
        UUID assignment = assignRole(createUser(email), "RECEPTIONIST", hospital.id, hospital.branch);
        Browser receptionist = signedInAs(email);
        assertThat(receptionist.get("/api/v1/me").<List<String>>json("$.permissions")).doesNotContain("URGENCY_SET");
        hospital.as("HOSPITAL_ADMIN").patch("/api/v1/staff/" + assignment, Json.of("canSetUrgency", true)).expectStatus(200);
        assertThat(receptionist.get("/api/v1/me").<List<String>>json("$.permissions")).contains("URGENCY_SET");
    }

    @Test
    void deactivatedDoctorLosesTheRoleAndTheSchedulePagesRefuseOverlaps() throws Exception {
        Hospital hospital = hospital("Doctor Hospital");
        Browser admin = hospital.as("HOSPITAL_ADMIN");
        admin.put("/api/v1/doctors/" + hospital.doctor + "/schedule", """
                {"shifts":[{"weekday":1,"starts":"09:00","ends":"13:00","walkInShare":0},
                           {"weekday":1,"starts":"12:00","ends":"15:00","walkInShare":0}]}""")
                .expectProblem(422, "RULE_VIOLATED");
        Browser doctor = hospital.asDoctor();
        doctor.get("/api/v1/doctors").expectStatus(200);
        admin.patch("/api/v1/doctors/" + hospital.doctor, Json.of("departmentId", hospital.department,
                "displayName", "Dr Meera Iyer", "active", false, "version", 0)).expectStatus(200);
        doctor.get("/api/v1/doctors").expectProblem(403, "ACCESS_DENIED");
    }

    @Test
    void disabledAccountIsSignedOutEverywhere() throws Exception {
        String email = uniqueEmail();
        UUID user = createUser(email);
        Browser person = signedInAs(email);
        Browser platform = superAdmin();
        assertThat(platform.get("/api/v1/platform/users?email=" + email).<List<String>>json("$[*].id"))
                .containsExactly(user.toString());
        platform.patch("/api/v1/platform/users/" + user + "/status", Json.of("status", "DISABLED")).expectStatus(200);
        person.get("/api/v1/me").expectStatus(401);
    }
}
