package com.queueless.queue.application;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

import com.queueless.branch.api.BranchDirectory;
import com.queueless.queue.domain.Queue;
import com.queueless.queue.domain.QueueDay;
import com.queueless.queue.persistence.QueueDayRepository;
import com.queueless.shared.tenancy.TenantContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Finds, creates and locks a queue's day. "Today" is the date at the branch, wherever the server runs. */
@Component
class QueueDays {

    private final QueueDayRepository days;
    private final BranchDirectory branches;
    private final JdbcClient jdbc;
    private final Clock clock;

    QueueDays(QueueDayRepository days, BranchDirectory branches, JdbcClient jdbc, Clock clock) {
        this.days = days;
        this.branches = branches;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    LocalDate today(Queue queue) {
        return LocalDate.now(clock.withZone(branches.find(queue.getBranchId()).orElseThrow().zone()));
    }

    /** Holds the row until the transaction ends. The first change of a day creates it. */
    QueueDay lockToday(Queue queue) {
        LocalDate today = today(queue);
        return days.lockOfDate(queue.getId(), today).orElseGet(() -> {
            jdbc.sql("INSERT INTO queue_day (organization_id, queue_id, service_date) VALUES (?, ?, ?) ON CONFLICT DO NOTHING")
                    .params(TenantContext.get(), queue.getId(), today).update();
            return days.lockOfDate(queue.getId(), today).orElseThrow();
        });
    }

    QueueDay lock(UUID dayId) {
        return days.lock(dayId).orElseThrow(QueueAccess::notFound);
    }
}
