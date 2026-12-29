package com.queueless.shared.messaging;

import java.time.Instant;
import java.util.List;

import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.GetResponse;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

/** Lets the platform administrator see whether messages flow, and try failed ones again. */
@Service
@PreAuthorize("hasAuthority('PLATFORM_MANAGE')")
class MessagingAdmin {

    private static final int REPLAY_LIMIT = 500;

    private final JdbcClient jdbc;
    private final AmqpAdmin admin;
    private final RabbitTemplate rabbit;
    private final List<EventConsumer> consumers;

    MessagingAdmin(JdbcClient jdbc, AmqpAdmin admin, RabbitTemplate rabbit, List<EventConsumer> consumers) {
        this.jdbc = jdbc;
        this.admin = admin;
        this.rabbit = rabbit;
        this.consumers = consumers.stream().filter(consumer -> !consumer.everyInstance()).toList();
    }

    record ConsumerState(String name, long waiting, long failed) {
    }

    record State(boolean brokerReachable, int unpublished, Instant oldestUnpublished, List<ConsumerState> consumers) {
    }

    State state() {
        record Unpublished(int count, Instant oldest) {
        }
        Unpublished unpublished = jdbc.sql("""
                SELECT count(*) AS count, min(created_at) AS oldest FROM outbox_event WHERE published_at IS NULL
                """).query((rs, i) -> new Unpublished(rs.getInt("count"),
                rs.getTimestamp("oldest") == null ? null : rs.getTimestamp("oldest").toInstant())).single();
        List<ConsumerState> states = List.of();
        boolean reachable = true;
        try {
            states = consumers.stream().map(consumer -> new ConsumerState(consumer.name(),
                    size(EventTopology.queue(consumer)), size(EventTopology.deadQueue(consumer.name())))).toList();
        } catch (AmqpException ex) {
            reachable = false;
        }
        return new State(reachable, unpublished.count(), unpublished.oldest(), states);
    }

    private long size(String queue) {
        QueueInformation info = admin.getQueueInfo(queue);
        return info == null ? 0 : info.getMessageCount();
    }

    /** Moves failed messages back to the start. Each is removed only after its copy was sent. */
    int replay(String consumer) {
        if (consumers.stream().noneMatch(known -> known.name().equals(consumer))) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        Integer moved = rabbit.execute(channel -> {
            int count = 0;
            channel.confirmSelect();
            GetResponse failed;
            while (count < REPLAY_LIMIT && (failed = channel.basicGet(EventTopology.deadQueue(consumer), false)) != null) {
                AMQP.BasicProperties fresh = failed.getProps().builder().headers(null).build();
                channel.basicPublish("", "queueless." + consumer, fresh, failed.getBody());
                channel.waitForConfirmsOrDie(5000);
                channel.basicAck(failed.getEnvelope().getDeliveryTag(), false);
                count++;
            }
            return count;
        });
        return moved == null ? 0 : moved;
    }
}
