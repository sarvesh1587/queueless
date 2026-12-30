package com.queueless.shared.web;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.queueless.support.Browser;
import com.queueless.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiContractIT extends IntegrationTest {

    private static final Path CONTRACT = Path.of("../docs/api/openapi.json");

    @Autowired
    private JsonMapper json;
    @LocalManagementPort
    private int managementPort;

    /** The client's types are generated from this file. Run with -Dopenapi.update=true after changing an endpoint. */
    @Test
    void committedContractMatchesTheCode() throws Exception {
        var spec = json.readTree(newBrowser().get("/v3/api-docs").expectStatus(200).response().getContentAsString());
        String current = json.rebuild().enable(SerializationFeature.INDENT_OUTPUT).build()
                .writeValueAsString(spec).replace("\r\n", "\n") + "\n";
        if (Boolean.getBoolean("openapi.update")) {
            Files.writeString(CONTRACT, current);
        }
        assertThat(Files.readString(CONTRACT)).isEqualTo(current);
    }

    @Test
    void validationErrorsNameTheFieldsAndTheRequest() throws Exception {
        var result = newBrowser().post("/api/v1/auth/register",
                "{\"email\":\"nope\",\"fullName\":\"\",\"password\":\"short\",\"phone\":\"12\"}");
        result.expectProblem(400, "VALIDATION_FAILED");
        assertThat(result.<List<String>>json("$.fieldErrors[*].field")).contains("email", "fullName", "password", "phone");
        assertThat(result.<String>json("$.requestId")).isEqualTo(result.response().getHeader("X-Request-Id"));
    }

    @Test
    void frameworkErrorsUseTheSameShape() throws Exception {
        Browser browser = newBrowser();
        browser.post("/api/v1/auth/login", "{not json").expectProblem(400, "MALFORMED_REQUEST");
        browser.get("/api/v1/auth/login").expectProblem(405, "REQUEST_FAILED");
        browser.get("/api/v1/auth/nothing-here").expectProblem(404, "NOT_FOUND");
        browser.get("/api/v1/anything").expectProblem(401, "NOT_AUTHENTICATED");
    }

    @Test
    void healthShowsNoDetails() throws Exception {
        RestClient monitoring = RestClient.create("http://localhost:" + managementPort + "/actuator");
        assertThat(monitoring.get().uri("/health/readiness").retrieve().body(String.class))
                .isEqualTo("{\"status\":\"UP\"}");
        assertThatThrownBy(() -> monitoring.get().uri("/env").retrieve().body(String.class))
                .isInstanceOf(HttpClientErrorException.Unauthorized.class);
    }
}
