package com.queueless.queue.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.queueless.queue.domain.QueueDay;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface QueueDayRepository extends JpaRepository<QueueDay, UUID> {

    Optional<QueueDay> findByQueueIdAndServiceDate(UUID queueId, LocalDate serviceDate);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from QueueDay d where d.queueId = :queueId and d.serviceDate = :serviceDate")
    Optional<QueueDay> lockOfDate(UUID queueId, LocalDate serviceDate);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from QueueDay d where d.id = :id")
    Optional<QueueDay> lock(UUID id);

    @Query("select d.id from QueueDay d where d.status <> 'CLOSED' and d.serviceDate < :before")
    List<UUID> findForgotten(LocalDate before);

    /** Days with a waiting token that staff marked urgent and nobody was alerted about yet. */
    @Query("""
            select distinct t.queueDayId from QueueToken t, QueueDay d
            where d.id = t.queueDayId and d.status <> 'CLOSED' and t.status = 'WAITING'
              and t.urgency in ('URGENT', 'EMERGENCY') and t.urgentAlertAt is null
            """)
    List<UUID> findWithUrgent();
}
