package com.queueless.realtime;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import com.queueless.support.Browser;
import com.queueless.support.Hospital;
import com.queueless.support.IntegrationTest;
import com.queueless.support.Json;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Uses a real WebSocket connection, as a browser does. */
class LiveUpdatesIT extends IntegrationTest {

    @LocalServerPort
    private int port;
    private final WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
    private Hospital hospital;
    private UUID queue;
    private Browser desk;

    @BeforeEach
    void morningAtTheHospital() throws Exception {
        clock.moveToNext(LocalTime.of(10, 0));
        hospital = hospital("Live Hospital");
        queue = hospital.addQueue(hospital.doctor, "A");
        desk = hospital.as("RECEPTIONIST");
    }

    @AfterEach
    void stopClient() {
        client.stop();
    }

    /** Collects what arrives. A refused subscription closes the connection, which ends up here as "closed". */
    private static final class Ear extends StompSessionHandlerAdapter {
        final BlockingQueue<String> heard = new LinkedBlockingQueue<>();

        @Override
        public Type getPayloadType(StompHeaders headers) {
            return byte[].class;
        }

        @Override
        public void handleFrame(StompHeaders headers, Object payload) {
            heard.add(headers.containsKey("message") ? "refused" : new String((byte[]) payload, StandardCharsets.UTF_8));
        }

        @Override
        public void handleTransportError(StompSession session, Throwable error) {
            heard.add("refused");
        }

        String next() throws InterruptedException {
            return heard.poll(10, TimeUnit.SECONDS);
        }
    }

    private StompSession connect(Browser who, Ear ear, String origin) throws Exception {
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        if (who != null) {
            headers.add("Cookie", "ql_access=" + who.cookie("ql_access"));
        }
        if (origin != null) {
            headers.setOrigin(origin);
        }
        return client.connectAsync("ws://localhost:" + port + "/api/ws", headers, new StompHeaders(), ear)
                .get(10, TimeUnit.SECONDS);
    }

    private Ear listen(Browser who, String destination, String displayKey) throws Exception {
        Ear ear = new Ear();
        StompSession session = connect(who, ear, null);
        StompHeaders headers = new StompHeaders();
        headers.setDestination(destination);
        if (displayKey != null) {
            headers.add("display-key", displayKey);
        }
        session.subscribe(headers, ear);
        return ear;
    }

    private void addWalkIn() throws Exception {
        desk.command("/api/v1/queues/" + queue + "/tokens", Json.of("patientId", hospital.addPatient("Private Name")))
                .expectStatus(201);
    }

    /** The subscription is confirmed by nothing, so changes are repeated until one is heard. */
    private void expectSignal(Ear ear) throws Exception {
        String heard = null;
        for (int i = 0; i < 20 && heard == null; i++) {
            addWalkIn();
            heard = ear.heard.poll(500, TimeUnit.MILLISECONDS);
        }
        assertThat(heard).contains("\"queueId\":\"" + queue + "\"").contains("\"revision\"").doesNotContain("Private");
    }

    @Test
    void staffHearAboutChangesInTheirBranch() throws Exception {
        expectSignal(listen(desk, "/topic/branches." + hospital.branch, null));
        expectSignal(listen(hospital.asDoctor(), "/topic/queues." + queue, null));
    }

    @Test
    void patientsMayListenOnlyWhileTheyHaveAToken() throws Exception {
        Browser asha = hospital.asNewPatient();
        assertThat(listen(asha, "/topic/queues." + queue, null).next()).isEqualTo("refused");
        asha.command("/api/v1/me/tokens", Json.of("queueId", queue)).expectStatus(201);
        expectSignal(listen(asha, "/topic/queues." + queue, null));
        assertThat(listen(asha, "/topic/branches." + hospital.branch, null).next()).isEqualTo("refused");
    }

    @Test
    void otherHospitalsAndStrangersAreRefused() throws Exception {
        Browser stranger = hospital("Other Hospital").as("HOSPITAL_ADMIN");
        for (String topic : List.of("/topic/queues." + queue, "/topic/branches." + hospital.branch, "/topic/*",
                "/topic/displays." + hospital.branch, "/user/" + hospital.doctorUser + "/queue/notifications")) {
            assertThat(listen(stranger, topic, null).next()).as(topic).isEqualTo("refused");
            assertThat(listen(null, topic, null).next()).as(topic).isEqualTo("refused");
        }
    }

    @Test
    void screenListensWithItsKey() throws Exception {
        String key = hospital.as("BRANCH_MANAGER").post("/api/v1/displays",
                Json.of("branchId", hospital.branch, "name", "Lobby", "queueIds", List.of())).json("$.key");
        expectSignal(listen(null, "/topic/displays." + hospital.branch, key));
        assertThat(listen(null, "/topic/displays." + hospital.branch, key + "x").next()).isEqualTo("refused");
    }

    @Test
    void clientsCannotSendAndOtherSitesCannotConnect() throws Exception {
        Ear ear = new Ear();
        connect(desk, ear, null).send("/topic/branches." + hospital.branch, new byte[] {1});
        assertThat(ear.next()).isEqualTo("refused");
        // The public address differs from the port this test connects to, as it does behind nginx.
        assertThat(connect(desk, new Ear(), "https://queueless.test").isConnected()).isTrue();
        assertThatThrownBy(() -> connect(desk, new Ear(), "https://evil.example")).hasMessageContaining("403");
    }
}
