package com.queueless.queue.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.queueless.queue.domain.Queue;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface QueueRepository extends JpaRepository<Queue, UUID> {

    @Query("select q from Queue q where q.id = :id")
    Optional<Queue> findInTenant(UUID id);

    List<Queue> findAllByOrderByName();

    Optional<Queue> findByDoctorIdAndActiveTrue(UUID doctorId);

    @Query("select q from Queue q where q.departmentId = :departmentId and q.doctorId is null and q.active")
    Optional<Queue> findPool(UUID departmentId);
}
