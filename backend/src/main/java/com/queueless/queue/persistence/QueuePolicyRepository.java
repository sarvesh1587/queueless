package com.queueless.queue.persistence;

import java.util.Optional;
import java.util.UUID;

import com.queueless.queue.domain.QueuePolicy;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface QueuePolicyRepository extends JpaRepository<QueuePolicy, UUID> {

    @Query("select p from QueuePolicy p where p.queueId = :queueId")
    Optional<QueuePolicy> findOfQueue(UUID queueId);
}
