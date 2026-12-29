package com.queueless.shared.messaging;

import java.time.LocalTime;
import java.util.Map;
import java.util.UUID;

import com.queueless.support.Browser;
import com.queueless.support.FlakyConsumer;
import com.queueless.support.Hospital;
import com.queueless.support.IntegrationTest;
import com.queueless.support.Json;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MessagingIT extends IntegrationTest {

    @Autowired
    private Outbox outbox;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private RabbitTemplate rabbit;
    @Autowired
    private FlakyConsumer consumer;

    @BeforeEach
    void forgetEarlierTests() {
        consumer.handled.clear();
        consumer.failuresLeft = 0;
    }

    private void send() {
        transaction.executeWithoutResult(status -> outbox.add(FlakyConsumer.TYPE, Map.of("n", 1)));
    }

    @Test
    void eventExistsOnlyIfItsTransactionCommits() throws Exception {
        transaction.executeWithoutResult(status -> {
            outbox.add(FlakyConsumer.TYPE, Map.of("n", 1));
            status.setRollbackOnly();
        });
        send();
        eventually(() -> assertThat(consumer.handled).hasSize(1));
        assertThatThrownBy(() -> outbox.add(FlakyConsumer.TYPE, Map.of())).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void sameMessageTwiceIsHandledOnce() throws Exception {
        UUID id = UUID.randomUUID();
        Message message = MessageBuilder.withBody(Json.of("id", id, "type", FlakyConsumer.TYPE, "createdAt",
                "2027-01-01T00:00:00Z", "payload", Map.of()).getBytes()).setMessageId(id.toString()).build();
        rabbit.send("queueless.events", FlakyConsumer.TYPE, message);
        rabbit.send("queueless.events", FlakyConsumer.TYPE, message);
        send();
        eventually(() -> assertThat(consumer.handled).hasSize(2));
        assertThat(consumer.handled).containsOnlyOnce(id);
    }

    @Test
    void failingMessageIsRetriedThenKeptAndCanBeReplayed() throws Exception {
        String admin = uniqueEmail();
        assignRole(createUser(admin), "SUPER_ADMIN", null, null);
        Browser platform = signedInAs(admin);
        consumer.failuresLeft = 2;
        send();
        eventually(() -> assertThat(consumer.handled).hasSize(1));
        consumer.failuresLeft = 3;
        send();
        String failed = "$.consumers[?(@.name=='flaky')].failed";
        eventually(() -> assertThat(platform.get("/api/v1/platform/messaging").expectStatus(200)
                .json(failed).toString()).isEqualTo("[1]"));
        assertThat(consumer.handled).hasSize(1);
        assertThat(platform.post("/api/v1/platform/messaging/flaky/replay", null).expectStatus(200)
                .<Integer>json("$.replayed")).isOne();
        eventually(() -> assertThat(consumer.handled).hasSize(2));
        platform.post("/api/v1/platform/messaging/nobody/replay", null).expectProblem(404, "NOT_FOUND");
    }

    @Test
    void workGoesOnWhileTheBrokerIsDown() throws Exception {
        clock.moveToNext(LocalTime.of(10, 0));
        Hospital hospital = hospital("Outage Hospital");
        UUID queue = hospital.addQueue(hospital.doctor, "A");
        Browser desk = hospital.as("RECEPTIONIST");
        RABBIT.execInContainer("rabbitmqctl", "stop_app");
        try {
            desk.command("/api/v1/queues/" + queue + "/tokens", Json.of("patientId", hospital.addPatient("Asha")))
                    .expectStatus(201);
            send();
            assertThat(ownerDb.sql("SELECT count(*) FROM outbox_event WHERE published_at IS NULL")
                    .query(Integer.class).single()).isGreaterThanOrEqualTo(2);
        } finally {
            RABBIT.execInContainer("rabbitmqctl", "start_app");
        }
        eventually(() -> assertThat(consumer.handled).hasSize(1));
    }
}
