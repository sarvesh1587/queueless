package com.queueless.patient.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.queueless.patient.domain.Patient;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PatientRepository extends JpaRepository<Patient, UUID> {

    @Query("select p from Patient p where p.id = :id")
    Optional<Patient> findInTenant(UUID id);

    Optional<Patient> findByUserId(UUID userId);

    List<Patient> findByIdIn(Collection<UUID> ids);

    /** {@code text} is lower case with LIKE wildcards already escaped; {@code digits} is empty when none were typed. */
    @Query("""
            select p from Patient p
            where lower(p.fullName) like concat(:text, '%') escape '!'
               or lower(p.fullName) like concat('% ', :text, '%') escape '!'
               or lower(p.patientNumber) = :text
               or (:digits <> '' and p.phone like concat('%', :digits, '%'))
            order by p.fullName, p.id
            """)
    Page<Patient> search(String text, String digits, Pageable page);
}
