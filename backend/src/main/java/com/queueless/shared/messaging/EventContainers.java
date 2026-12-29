package com.queueless.shared.messaging;

import java.util.List;

import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.context.SmartLifecycle;

/** Starts and stops all listeners with the application. */
class EventContainers implements SmartLifecycle {

    private final List<SimpleMessageListenerContainer> containers;
    private volatile boolean running;

    EventContainers(List<SimpleMessageListenerContainer> containers) {
        this.containers = containers;
    }

    @Override
    public void start() {
        containers.forEach(SimpleMessageListenerContainer::start);
        running = true;
    }

    @Override
    public void stop() {
        containers.forEach(SimpleMessageListenerContainer::stop);
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
