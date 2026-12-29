package com.queueless.realtime;

import java.util.Map;
import java.util.Set;

import com.queueless.notification.api.NotificationCreated;
import com.queueless.queue.api.QueueChanged;
import com.queueless.shared.messaging.Event;
import com.queueless.shared.messaging.EventConsumer;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Passes changes on to the browsers connected to this instance. Every instance does this for its own. */
@Component
class LiveUpdates implements EventConsumer {

    private final SimpMessagingTemplate sockets;
    private final JsonMapper json;

    LiveUpdates(SimpMessagingTemplate sockets, JsonMapper json) {
        this.sockets = sockets;
        this.json = json;
    }

    @Override
    public String name() {
        return "live-updates";
    }

    @Override
    public boolean everyInstance() {
        return true;
    }

    @Override
    public Set<String> types() {
        return Set.of(QueueChanged.TYPE, NotificationCreated.TYPE);
    }

    @Override
    public void handle(Event event, boolean lastAttempt) {
        if (event.type().equals(QueueChanged.TYPE)) {
            QueueChanged change = json.treeToValue(event.payload(), QueueChanged.class);
            Object signal = Map.of("queueId", change.queueId(), "revision", change.revision());
            sockets.convertAndSend("/topic/queues." + change.queueId(), signal);
            sockets.convertAndSend("/topic/branches." + change.branchId(), signal);
            sockets.convertAndSend("/topic/displays." + change.branchId(), signal);
        } else {
            NotificationCreated created = json.treeToValue(event.payload(), NotificationCreated.class);
            sockets.convertAndSendToUser(created.userId().toString(), "/queue/notifications",
                    Map.of("notificationId", created.notificationId()));
        }
    }
}
