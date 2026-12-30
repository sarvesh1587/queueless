package com.queueless.shared.messaging;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.springframework.amqp.core.AnonymousQueue;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * One topic exchange, and for each durable consumer: its queue, one queue per retry delay whose messages fall back
 * into the first when their time is up, and a queue for messages that failed every time.
 */
@Configuration
class EventTopology {

    static final String EXCHANGE = "queueless.events";

    static String queue(EventConsumer consumer) {
        return "queueless." + consumer.name();
    }

    static String retryQueue(EventConsumer consumer, Duration delay) {
        return queue(consumer) + ".retry." + delay.toMillis();
    }

    static String deadQueue(String consumer) {
        return "queueless." + consumer + ".dead";
    }

    @Bean
    Declarables eventQueues(List<EventConsumer> consumers, MessagingProperties properties) {
        TopicExchange exchange = new TopicExchange(EXCHANGE);
        List<Declarable> all = new ArrayList<>(List.of(exchange));
        for (EventConsumer consumer : consumers) {
            if (consumer.everyInstance()) {
                continue;
            }
            Queue main = QueueBuilder.durable(queue(consumer)).build();
            all.add(main);
            all.add(QueueBuilder.durable(deadQueue(consumer.name())).build());
            properties.retryDelays().forEach(delay -> all.add(QueueBuilder.durable(retryQueue(consumer, delay))
                    .ttl((int) delay.toMillis()).deadLetterExchange("").deadLetterRoutingKey(main.getName()).build()));
            consumer.types().forEach(type -> all.add(BindingBuilder.bind(main).to(exchange).with(type)));
        }
        return new Declarables(all);
    }

    /** One listener per consumer, so a slow one does not hold up the others. */
    @Bean
    EventContainers eventContainers(List<EventConsumer> consumers, ConnectionFactory connections, EventProcessor processor,
                                    DefaultListableBeanFactory beans, ApplicationContext context) {
        List<SimpleMessageListenerContainer> containers = new ArrayList<>();
        for (EventConsumer consumer : consumers) {
            SimpleMessageListenerContainer container = new SimpleMessageListenerContainer(connections);
            String queueName;
            if (consumer.everyInstance()) {
                Queue own = new AnonymousQueue();
                queueName = own.getName();
                TopicExchange exchange = new TopicExchange(EXCHANGE);
                List<Declarable> parts = new ArrayList<>(List.of(own));
                consumer.types().forEach(type -> parts.add(BindingBuilder.bind(own).to(exchange).with(type)));
                beans.registerSingleton(consumer.name() + "InstanceQueue", new Declarables(parts));
            } else {
                queueName = queue(consumer);
            }
            container.setQueueNames(queueName);
            container.setMessageListener(message -> processor.process(consumer, message));
            container.setPrefetchCount(20);
            // Continues the trace named in the message, so one trace shows the request and what it set off.
            container.setListenerId(consumer.name());
            container.setApplicationContext(context);
            container.setObservationEnabled(true);
            // The broker may be down at startup. The container then keeps trying in the background.
            container.setMissingQueuesFatal(false);
            container.setRecoveryInterval(5000);
            container.afterPropertiesSet();
            containers.add(container);
        }
        return new EventContainers(containers);
    }
}
