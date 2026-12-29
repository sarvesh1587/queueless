package com.queueless.realtime;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.queueless.queue.api.QueueWatch;
import com.queueless.realtime.SessionHandshakeHandler.Listener;
import com.queueless.shared.security.CurrentUser;
import com.queueless.shared.tenancy.TenantContext;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.stereotype.Component;

/**
 * Checks each subscription with the same rules as the REST API and refuses everything else, including any message a
 * client tries to send. Messages say only that something changed, and the client then reads it through the API, so
 * even a subscription that outlives a permission reveals nothing.
 */
@Component
class SubscriptionGuard implements ChannelInterceptor {

    private static final Pattern TOPIC = Pattern.compile("/topic/(queues|branches|displays)\\.([0-9a-f-]{36})");
    private static final String OWN = "/user/queue/notifications";

    private final QueueWatch queues;

    SubscriptionGuard(QueueWatch queues) {
        this.queues = queues;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor frame = StompHeaderAccessor.wrap(message);
        SimpMessageType type = frame.getMessageType();
        if (type == SimpMessageType.MESSAGE || (type == SimpMessageType.SUBSCRIBE && !mayListen(frame))) {
            throw new MessageDeliveryException(message, "Not allowed");
        }
        return message;
    }

    private boolean mayListen(StompHeaderAccessor frame) {
        String destination = frame.getDestination() == null ? "" : frame.getDestination();
        CurrentUser user = frame.getUser() instanceof Listener listener ? listener.user() : null;
        if (destination.equals(OWN)) {
            return user != null;
        }
        Matcher topic = TOPIC.matcher(destination);
        if (!topic.matches()) {
            return false;
        }
        UUID id = UUID.fromString(topic.group(2));
        if (topic.group(1).equals("displays")) {
            String key = frame.getFirstNativeHeader("display-key");
            return key != null && queues.isDisplayOf(key, id);
        }
        return user != null && user.organizationId() != null && TenantContext.callAs(user.organizationId(),
                () -> topic.group(1).equals("queues") ? queues.mayWatchQueue(user, id) : queues.mayWatchBranch(user, id));
    }
}
