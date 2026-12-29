package com.queueless.doctor.persistence;

import java.util.List;
import java.util.UUID;

import com.queueless.doctor.domain.DoctorSchedule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface DoctorScheduleRepository extends JpaRepository<DoctorSchedule, UUID> {

    List<DoctorSchedule> findByDoctorIdOrderByWeekdayAscStartsAsc(UUID doctorId);

    @Modifying
    @Query("delete from DoctorSchedule s where s.doctorId = :doctorId")
    void clear(UUID doctorId);
}
