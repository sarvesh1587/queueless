package com.queueless.department.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.queueless.department.domain.Department;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DepartmentRepository extends JpaRepository<Department, UUID> {

    List<Department> findAllByOrderByName();

    @Query("select d from Department d where d.id = :id")
    Optional<Department> findInTenant(UUID id);
}
