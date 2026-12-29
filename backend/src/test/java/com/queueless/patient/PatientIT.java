package com.queueless.patient;

import java.util.List;
import java.util.UUID;

import com.queueless.support.Browser;
import com.queueless.support.Hospital;
import com.queueless.support.IntegrationTest;
import com.queueless.support.Json;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PatientIT extends IntegrationTest {

    @Test
    void numbersAreUniqueWhenManyDesksRegisterAtOnce() throws Exception {
        Browser desk = hospital("Busy Hospital").as("RECEPTIONIST");
        desk.get("/api/v1/me");
        String access = desk.cookie("ql_access");
        List<String> numbers = inParallel(12, i -> () -> {
            Browser tab = newBrowser();
            tab.setCookie("ql_access", access);
            return tab.post("/api/v1/patients", Json.of("fullName", "Person " + i)).expectStatus(201).json("$.patientNumber");
        });
        assertThat(numbers).doesNotHaveDuplicates().contains("P000001", "P000012");
    }

    @Test
    void searchFindsByNamePhoneAndNumberAndTreatsWildcardsAsText() throws Exception {
        Browser desk = hospital("Search Hospital").as("RECEPTIONIST");
        var saved = desk.post("/api/v1/patients", Json.of("fullName", "Sunita Pawar", "phone", "+919812345678"))
                .expectStatus(201);
        for (String query : List.of("suni", "pawar", "98123", saved.<String>json("$.patientNumber"))) {
            assertThat(desk.get("/api/v1/patients?query=" + query).<List<String>>json("$.items[*].fullName"))
                    .as(query).containsExactly("Sunita Pawar");
        }
        assertThat(desk.get("/api/v1/patients?query=__").<List<?>>json("$.items")).isEmpty();
    }

    @Test
    void walkInRecordIsConnectedOnlyByACodeFromReception() throws Exception {
        Hospital hospital = hospital("Link Hospital");
        UUID record = hospital.addPatient("Sunita Pawar");
        String code = hospital.as("RECEPTIONIST").post("/api/v1/patients/" + record + "/link-code", null)
                .expectStatus(201).json("$.code");
        String email = uniqueEmail();
        createUser(email);
        Browser person = signedInAs(email);
        person.post("/api/v1/me/patient-links", Json.of("organizationId", hospital.id, "code", "00000000x"))
                .expectProblem(422, "LINK_CODE_INVALID");
        person.post("/api/v1/me/patient-links", Json.of("organizationId", hospital.id, "code", code)).expectStatus(204);
        assertThat(person.get("/api/v1/me").<String>json("$.contexts[0].role")).isEqualTo("PATIENT");
        String second = uniqueEmail();
        createUser(second);
        signedInAs(second).post("/api/v1/me/patient-links", Json.of("organizationId", hospital.id, "code", code))
                .expectProblem(422, "LINK_CODE_INVALID");
    }

    @Test
    void openingARecordIsAudited() throws Exception {
        Hospital hospital = hospital("Audit Hospital");
        UUID record = hospital.addPatient("Sunita Pawar");
        hospital.as("RECEPTIONIST").get("/api/v1/patients/" + record).expectStatus(200);
        assertThat(ownerDb.sql("SELECT count(*) FROM audit_log WHERE action = 'PATIENT_VIEWED' AND entity_id = ?")
                .param(record).query(Integer.class).single()).isOne();
    }
}
