package com.queueless.support;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;

/** A working hospital put straight into the database: one branch, one department, open every day from 8 to 20. */
public class Hospital {

    public final UUID id;
    public final UUID branch;
    public final UUID department;
    public final UUID visitType;
    public final UUID doctor;
    public final UUID doctorUser;
    private final IntegrationTest test;
    private final JdbcClient db;

    Hospital(IntegrationTest test, JdbcClient db, String name) {
        this.test = test;
        this.db = db;
        this.id = test.createOrganization(name);
        this.branch = test.createBranch(id, "MAIN");
        db.sql("""
                INSERT INTO branch_hours (organization_id, branch_id, weekday, opens, closes)
                SELECT ?, ?, d, '08:00', '20:00' FROM generate_series(1, 7) d
                """).params(id, branch).update();
        this.department = addDepartment(branch, "GEN");
        this.visitType = addVisitType(department, "Consultation", 15);
        this.doctorUser = test.createUser(IntegrationTest.uniqueEmail());
        this.doctor = addDoctor(doctorUser, department, "Dr Meera Iyer");
    }

    public UUID addDepartment(UUID branchId, String code) {
        return db.sql("INSERT INTO department (organization_id, branch_id, name, code) VALUES (?, ?, ?, ?) RETURNING id")
                .params(id, branchId, "Department " + code, code).query(UUID.class).single();
    }

    public UUID addVisitType(UUID departmentId, String name, int minutes) {
        return db.sql("""
                INSERT INTO consultation_type (organization_id, department_id, name, duration_minutes)
                VALUES (?, ?, ?, ?) RETURNING id
                """).params(id, departmentId, name, minutes).query(UUID.class).single();
    }

    /** Works every day from 9 to 17, with the doctor role that goes with the profile. */
    public UUID addDoctor(UUID userId, UUID departmentId, String name) {
        UUID doctorId = db.sql("""
                INSERT INTO doctor (organization_id, user_id, department_id, display_name) VALUES (?, ?, ?, ?) RETURNING id
                """).params(id, userId, departmentId, name).query(UUID.class).single();
        db.sql("""
                INSERT INTO doctor_schedule (organization_id, doctor_id, weekday, starts, ends)
                SELECT ?, ?, d, '09:00', '17:00' FROM generate_series(1, 7) d
                """).params(id, doctorId).update();
        UUID branchId = db.sql("SELECT branch_id FROM department WHERE id = ?").param(departmentId)
                .query(UUID.class).single();
        test.assignRole(userId, "DOCTOR", id, branchId);
        return doctorId;
    }

    /** A walk-in record without a login. */
    public UUID addPatient(String name) {
        return db.sql("""
                INSERT INTO patient (organization_id, patient_number, full_name, phone) VALUES (?, ?, ?, ?) RETURNING id
                """).params(id, "T" + UUID.randomUUID().toString().substring(0, 8), name, "+919800000001")
                .query(UUID.class).single();
    }

    /** Pass no doctor for a queue any doctor of the department serves. */
    public UUID addQueue(UUID doctorId, String code) {
        UUID queueId = db.sql("""
                INSERT INTO queue (organization_id, branch_id, department_id, doctor_id, name, code, allows_remote_join)
                VALUES (?, ?, ?, ?, ?, ?, true) RETURNING id
                """).params(id, branch, department, doctorId, "Queue " + code, code).query(UUID.class).single();
        db.sql("INSERT INTO queue_policy (organization_id, queue_id) VALUES (?, ?)").params(id, queueId).update();
        return queueId;
    }

    public Browser as(String role) throws Exception {
        boolean wholeHospital = role.equals("HOSPITAL_ADMIN") || role.equals("PATIENT");
        String email = IntegrationTest.uniqueEmail();
        test.assignRole(test.createUser(email), role, id, wholeHospital ? null : branch);
        return test.signedInAs(email);
    }

    public Browser asDoctor() throws Exception {
        return test.signedInAs(db.sql("SELECT email FROM app_user WHERE id = ?").param(doctorUser)
                .query(String.class).single());
    }

    /** Someone who has just started using this hospital through the app. */
    public Browser asNewPatient() throws Exception {
        String email = IntegrationTest.uniqueEmail();
        test.createUser(email);
        Browser browser = test.signedInAs(email);
        browser.post("/api/v1/me/hospitals", Json.of("organizationId", id)).expectStatus(204);
        String assignment = browser.get("/api/v1/me").json("$.contexts[0].assignmentId");
        browser.post("/api/v1/me/context", Json.of("assignmentId", assignment)).expectStatus(204);
        return browser;
    }
}
