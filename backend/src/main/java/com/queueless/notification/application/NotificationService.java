package com.queueless.notification.application;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.queueless.notification.api.NotificationType;
import com.queueless.notification.api.Notifications;
import com.queueless.shared.messaging.Outbox;
import com.queueless.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Takes requests for notifications, and is each person's inbox. */
@Service
@Transactional
public class NotificationService implements Notifications {

    static final String REQUESTED = "notification.requested";

    private final Outbox outbox;
    private final JdbcClient jdbc;

    NotificationService(Outbox outbox, JdbcClient jdbc) {
        this.outbox = outbox;
        this.jdbc = jdbc;
    }

    record Request(UUID patientId, UUID userId, NotificationType type, Map<String, String> details) {
    }

    @Override
    public void toPatient(UUID patientId, NotificationType type, Map<String, String> details) {
        outbox.add(REQUESTED, new Request(patientId, null, type, details));
    }

    @Override
    public void toUser(UUID userId, NotificationType type, Map<String, String> details) {
        outbox.add(REQUESTED, new Request(null, userId, type, details));
    }

    @Schema(requiredProperties = {"id", "type", "title", "body", "read", "createdAt"})
    public record Item(UUID id, NotificationType type, String title, String body, boolean read, Instant createdAt) {
    }

    @Schema(requiredProperties = {"unread", "items"})
    public record Inbox(int unread, List<Item> items) {
    }

    /** The newest messages in the hospital the person is working or registered in now. */
    @Transactional(readOnly = true)
    public Inbox inbox(CurrentUser user) {
        List<Item> items = jdbc.sql("""
                SELECT id, type, title, body, read_at IS NOT NULL AS read, created_at FROM notification
                WHERE user_id = ? ORDER BY created_at DESC, id DESC LIMIT 50
                """).param(user.userId()).query((rs, i) -> new Item(rs.getObject("id", UUID.class),
                NotificationType.valueOf(rs.getString("type")), rs.getString("title"), rs.getString("body"),
                rs.getBoolean("read"), rs.getTimestamp("created_at").toInstant())).list();
        int unread = jdbc.sql("SELECT count(*) FROM notification WHERE user_id = ? AND read_at IS NULL")
                .param(user.userId()).query(Integer.class).single();
        return new Inbox(unread, items);
    }

    public void markAllRead(CurrentUser user) {
        jdbc.sql("UPDATE notification SET read_at = now() WHERE user_id = ? AND read_at IS NULL")
                .param(user.userId()).update();
    }
}
