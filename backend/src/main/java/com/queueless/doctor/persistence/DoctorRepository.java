package com.queueless.doctor.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.queueless.doctor.domain.Doctor;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DoctorRepository extends JpaRepository<Doctor, UUID> {

    List<Doctor> findAllByOrderByDisplayName();

    Optional<Doctor> findByUserId(UUID userId);

    @Query("select d from Doctor d where d.id = :id")
    Optional<Doctor> findInTenant(UUID id);
}
