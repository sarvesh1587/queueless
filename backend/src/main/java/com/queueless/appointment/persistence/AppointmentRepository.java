package com.queueless.appointment.persistence;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.queueless.appointment.domain.Appointment;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AppointmentRepository extends JpaRepository<Appointment, UUID> {

    @Query("select a from Appointment a where a.id = :id")
    Optional<Appointment> findInTenant(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Appointment a where a.id = :id")
    Optional<Appointment> findForUpdate(UUID id);

    /** What takes up a doctor's time, including slots held for the waitlist. */
    @Query("""
            select a from Appointment a
            where a.doctorId = :doctorId and a.startsAt < :to and a.endsAt > :from
              and a.status in ('OFFERED', 'BOOKED', 'CONFIRMED', 'CHECKED_IN')
            order by a.startsAt
            """)
    List<Appointment> findTaken(UUID doctorId, Instant from, Instant to);

    @Query("""
            select a from Appointment a
            where a.branchId = :branchId and a.startsAt >= :from and a.startsAt < :to
              and (:doctorId is null or a.doctorId = :doctorId) and a.status <> 'OFFERED'
            order by a.startsAt, a.id
            """)
    List<Appointment> findOfDay(UUID branchId, Instant from, Instant to, UUID doctorId);

    @Query("""
            select a from Appointment a
            where a.doctorId in :doctorIds and a.startsAt >= :from and a.startsAt < :to
              and a.status in ('BOOKED', 'CONFIRMED')
            """)
    List<Appointment> findExpected(Collection<UUID> doctorIds, Instant from, Instant to);

    /** Row-level security keeps this native query within the hospital. */
    @Query(value = """
            SELECT id FROM appointment
            WHERE status IN ('BOOKED', 'CONFIRMED') AND reminder_sent_at IS NULL AND starts_at > :now AND starts_at <= :until
            ORDER BY starts_at LIMIT 200 FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<UUID> lockForReminder(Instant now, Instant until);

    @Query(value = """
            SELECT id FROM appointment WHERE status = 'OFFERED' AND offer_expires_at <= :now
            ORDER BY offer_expires_at LIMIT 200 FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<UUID> lockExpiredOffers(Instant now);

    @Query(value = """
            SELECT id FROM appointment
            WHERE department_id = :departmentId AND status IN ('BOOKED', 'CONFIRMED') AND starts_at <= :latestStart
            ORDER BY starts_at LIMIT 200 FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<UUID> lockMissed(UUID departmentId, Instant latestStart);

    @Query("""
            select count(a) > 0 from Appointment a
            where a.patientId = :patientId and a.startsAt < :to and a.endsAt > :from
              and a.status in ('OFFERED', 'BOOKED', 'CONFIRMED', 'CHECKED_IN')
            """)
    boolean isPatientTaken(UUID patientId, Instant from, Instant to);

    @Query("select a from Appointment a where a.patientId = :patientId order by a.startsAt desc limit 100")
    List<Appointment> findOfPatient(UUID patientId);
}
