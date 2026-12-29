package com.queueless.queue.persistence;

import java.time.LocalDate;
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
}
