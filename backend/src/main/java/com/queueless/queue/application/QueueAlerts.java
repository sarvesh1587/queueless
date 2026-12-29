package com.queueless.queue.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.queueless.auth.api.Accounts;
import com.queueless.notification.api.NotificationType;
import com.queueless.notification.api.Notifications;
import com.queueless.organization.api.EachHospital;
import com.queueless.queue.api.QueueChanged;
import com.queueless.queue.domain.Queue;
import com.queueless.queue.domain.QueueDay;
import com.queueless.queue.domain.QueueToken;
import com.queueless.queue.domain.TokenStatus;
import com.queueless.queue.persistence.QueueDayRepository;
import com.queueless.queue.persistence.QueuePolicyRepository;
import com.queueless.queue.persistence.QueueRepository;
import com.queueless.queue.persistence.QueueTokenRepository;
import com.queueless.shared.messaging.Event;
import com.queueless.shared.messaging.EventConsumer;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Tells patients that they are almost next, and staff that an urgent patient has waited too long. */
@Component
public class QueueAlerts implements EventConsumer {

    private static final int NEARLY_NEXT = 3;

    private final QueueRepository queues;
    private final QueueDayRepository dayRows;
    private final QueueTokenRepository tokens;
    private final QueuePolicyRepository policies;
    private final QueueDays days;
    private final QueueService service;
    private final LineForecast forecasts;
    private final Notifications notifications;
    private final Accounts accounts;
    private final EachHospital hospitals;
    private final TransactionTemplate transaction;
    private final JsonMapper json;
    private final Clock clock;

    QueueAlerts(QueueRepository queues, QueueDayRepository dayRows, QueueTokenRepository tokens,
                QueuePolicyRepository policies, QueueDays days, QueueService service, LineForecast forecasts,
                Notifications notifications, Accounts accounts, EachHospital hospitals, TransactionTemplate transaction,
                JsonMapper json, Clock clock) {
        this.queues = queues;
        this.dayRows = dayRows;
        this.tokens = tokens;
        this.policies = policies;
        this.days = days;
        this.service = service;
        this.forecasts = forecasts;
        this.notifications = notifications;
        this.accounts = accounts;
        this.hospitals = hospitals;
        this.transaction = transaction;
        this.json = json;
        this.clock = clock;
    }

    @Override
    public String name() {
        return "queue-alerts";
    }

    @Override
    public Set<String> types() {
        return Set.of(QueueChanged.TYPE);
    }

    /** Runs after every change to a line. Older changes are skipped, because a newer event is on its way. */
    @Override
    public void handle(Event event, boolean lastAttempt) {
        QueueChanged change = json.treeToValue(event.payload(), QueueChanged.class);
        Queue queue = queues.findInTenant(change.queueId()).orElseThrow();
        LocalDate today = days.today(queue);
        if (dayRows.findByQueueIdAndServiceDate(queue.getId(), today)
                .filter(day -> day.getRevision() == change.revision()).isEmpty()) {
            return;
        }
        QueueDay day = days.lockToday(queue);
        List<QueueToken> active = tokens.findByQueueDayIdAndStatusIn(day.getId(), TokenService.ACTIVE);
        LineForecast.Forecast forecast = forecasts.of(queue, day, active);
        Map<UUID, QueueToken> byId = QueueBoard.byId(active, QueueToken::getId);
        Instant now = clock.instant();
        forecast.calls().forEach((id, expected) -> byId.get(id).rememberEstimate(expected));
        for (int ahead = 0; ahead < Math.min(NEARLY_NEXT, forecast.line().size()); ahead++) {
            QueueToken token = byId.get(forecast.line().get(ahead));
            // Someone who has just arrived is in the waiting area anyway.
            boolean justCame = token.getQueuedAt().isAfter(now.minus(Duration.ofMinutes(2)));
            if (!justCame && token.announceApproaching(now)) {
                notifications.toPatient(token.getPatientId(), NotificationType.TOKEN_APPROACHING,
                        Map.of("code", token.getCode(), "ahead", ahead == 0 ? "nobody" : ahead == 1 ? "1 person"
                                : ahead + " people"));
            }
        }
        tokens.saveAll(active);
    }

    @Scheduled(initialDelay = 30_000, fixedDelay = 60_000)
    public void alertAboutUrgentPatients() {
        hospitals.run("urgent-alert", organizationId -> {
            List<UUID> dayIds = transaction.execute(status -> dayRows.findWithUrgent());
            dayIds.forEach(dayId -> transaction.executeWithoutResult(status -> alert(organizationId, dayId)));
        });
    }

    private void alert(UUID organizationId, UUID dayId) {
        QueueDay day = days.lock(dayId);
        Queue queue = queues.findInTenant(day.getQueueId()).orElseThrow();
        int limit = policies.findOfQueue(queue.getId()).orElseThrow().getUrgentAlertMinutes();
        Instant now = clock.instant();
        for (QueueToken token : tokens.findByQueueDayIdAndStatusIn(dayId, List.of(TokenStatus.WAITING))) {
            if (token.raiseUrgentAlert(limit, now)) {
                tokens.save(token);
                Map<String, String> details = Map.of("code", token.getCode(), "queue", queue.getName(), "minutes",
                        String.valueOf(Duration.between(token.getWaitStartsAt(), now).toMinutes()));
                accounts.holders(organizationId, queue.getBranchId(), Set.of("BRANCH_MANAGER", "RECEPTIONIST"))
                        .forEach(user -> notifications.toUser(user, NotificationType.URGENT_WAITING, details));
            }
        }
    }

    /** Closes days that everyone forgot, once it is another day everywhere. */
    @Scheduled(initialDelay = 120_000, fixedDelay = 3_600_000)
    public void closeForgottenDays() {
        hospitals.run("close-days", organizationId -> {
            LocalDate before = LocalDate.now(clock).minusDays(1);
            List<UUID> dayIds = transaction.execute(status -> dayRows.findForgotten(before));
            dayIds.forEach(service::closeForgotten);
        });
    }
}
