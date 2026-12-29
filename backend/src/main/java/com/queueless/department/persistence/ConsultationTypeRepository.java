package com.queueless.department.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.queueless.department.domain.ConsultationType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ConsultationTypeRepository extends JpaRepository<ConsultationType, UUID> {

    List<ConsultationType> findAllByOrderByName();

    @Query("select t from ConsultationType t where t.id = :id")
    Optional<ConsultationType> findInTenant(UUID id);
}
