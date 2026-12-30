package com.queueless.shared.observability;

import java.time.LocalTime;
import java.util.UUID;

import com.queueless.support.Browser;
import com.queueless.support.Hospital;
import com.queueless.support.IntegrationTest;
import com.queueless.support.Json;
import org.junit.jupiter.api.Test;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@AutoConfigureMetrics
@AutoConfigureTracing
class ObservabilityIT extends IntegrationTest {

    @LocalManagementPort
    private int managementPort;
    @LocalServerPort
    private int publicPort;

    @Test
    void metricsShowTheWorkOnTheManagementPortOnly() throws Exception {
        clock.moveToNext(LocalTime.of(10, 0));
        Hospital hospital = hospital("Measured Hospital");
        UUID queue = hospital.addQueue(hospital.doctor, "A");
        Browser desk = hospital.as("RECEPTIONIST");
        desk.command("/api/v1/queues/" + queue + "/tokens", Json.of("patientId", hospital.addPatient("Asha")))
                .expectStatus(201);
        desk.command("/api/v1/queues/" + queue + "/call-next", "{}").expectStatus(200);

        eventually(() -> {
            String metrics = RestClient.create("http://localhost:" + managementPort).get().uri("/actuator/prometheus")
                    .retrieve().body(String.class);
            assertThat(metrics).contains("queueless_tokens_issued_total{", "queueless_tokens_waited_seconds_count{",
                    "queueless_outbox_waiting", "queueless_outbox_oldest_seconds",
                    "queueless_events_total{", "queueless_sign_ins_total{", "http_server_requests_seconds_bucket{",
                    "hikaricp_connections_active").doesNotContain(hospital.id.toString());
        });
        RestClient visitor = RestClient.create("http://localhost:" + publicPort);
        assertThatThrownBy(() -> visitor.get().uri("/actuator/prometheus").retrieve().body(String.class))
                .isInstanceOf(HttpClientErrorException.class);
    }

    @Test
    void eventKeepsTheTraceOfTheRequestThatCausedIt() throws Exception {
        clock.moveToNext(LocalTime.of(10, 0));
        Hospital hospital = hospital("Traced Hospital");
        UUID queue = hospital.addQueue(hospital.doctor, "A");
        hospital.as("RECEPTIONIST").command("/api/v1/queues/" + queue + "/tokens",
                Json.of("patientId", hospital.addPatient("Asha"))).expectStatus(201);
        assertThat(ownerDb.sql("SELECT traceparent FROM outbox_event WHERE organization_id = ?")
                .param(hospital.id).query(String.class).list())
                .isNotEmpty().allMatch(trace -> trace != null && trace.matches("00-[0-9a-f]{32}-[0-9a-f]{16}-0[0-3]"));
    }
}
