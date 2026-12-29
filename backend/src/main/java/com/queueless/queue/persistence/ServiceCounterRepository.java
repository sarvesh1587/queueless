package com.queueless.queue.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.queueless.queue.domain.ServiceCounter;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ServiceCounterRepository extends JpaRepository<ServiceCounter, UUID> {

    @Query("select c from ServiceCounter c where c.id = :id")
    Optional<ServiceCounter> findInTenant(UUID id);

    List<ServiceCounter> findAllByOrderByName();
}
