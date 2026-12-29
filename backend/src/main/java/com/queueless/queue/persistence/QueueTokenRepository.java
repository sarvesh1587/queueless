package com.queueless.queue.persistence;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.queueless.queue.domain.QueueToken;
import com.queueless.queue.domain.TokenStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface QueueTokenRepository extends JpaRepository<QueueToken, UUID> {

    @Query("select t from QueueToken t where t.id = :id")
    Optional<QueueToken> findInTenant(UUID id);

    /** Only the ID: the token itself is read after its queue is locked. */
    @Query("select t.queueDayId from QueueToken t where t.id = :id")
    Optional<UUID> findQueueDayId(UUID id);

    @Query("select d.queueId from QueueDay d where d.id = :queueDayId")
    UUID findQueueId(UUID queueDayId);

    List<QueueToken> findByQueueDayIdAndStatusIn(UUID queueDayId, Collection<TokenStatus> statuses);

    @Query("""
            select count(t) > 0 from QueueToken t
            where t.queueDayId = :queueDayId and t.patientId = :patientId and t.status in :statuses
            """)
    boolean isInLine(UUID queueDayId, UUID patientId, Collection<TokenStatus> statuses);

    @Query("""
            select count(t) > 0 from QueueToken t
            where t.servingDoctorId = :doctorId and t.serviceDate = :date and t.status = :status
            """)
    boolean isDoctorWith(UUID doctorId, LocalDate date, TokenStatus status);

    @Query("select t from QueueToken t where t.patientId = :patientId order by t.queuedAt desc limit 50")
    List<QueueToken> findOfPatient(UUID patientId);
}
