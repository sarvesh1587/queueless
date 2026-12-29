package com.queueless.doctor.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.queueless.doctor.domain.DoctorTimeOff;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DoctorTimeOffRepository extends JpaRepository<DoctorTimeOff, UUID> {

    List<DoctorTimeOff> findByDoctorIdAndEndsAtAfterOrderByStartsAt(UUID doctorId, Instant after);

    @Query("select t from DoctorTimeOff t where t.id = :id and t.doctorId = :doctorId")
    Optional<DoctorTimeOff> findOfDoctor(UUID id, UUID doctorId);
}
