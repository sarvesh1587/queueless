package com.queueless.appointment.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.queueless.appointment.domain.Appointment;
import com.queueless.appointment.domain.SlotCalculator;
import com.queueless.appointment.domain.SlotCalculator.Slot;
import com.queueless.appointment.persistence.AppointmentRepository;
import com.queueless.branch.api.BranchDirectory;
import com.queueless.branch.api.BranchDirectory.BranchInfo;
import com.queueless.department.api.DepartmentDirectory;
import com.queueless.department.api.DepartmentDirectory.DepartmentInfo;
import com.queueless.department.api.DepartmentDirectory.VisitType;
import com.queueless.doctor.api.DoctorDirectory;
import com.queueless.doctor.api.DoctorDirectory.DoctorInfo;
import com.queueless.organization.api.PlatformSettings;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.Constraints;
import com.queueless.shared.error.ErrorCode;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Knows which times are free and saves an appointment into one of them. */
@Component
class BookingCalendar {

    private final AppointmentRepository appointments;
    private final DoctorDirectory doctors;
    private final DepartmentDirectory departments;
    private final BranchDirectory branches;
    private final PlatformSettings settings;
    private final JdbcClient jdbc;
    private final Clock clock;

    BookingCalendar(AppointmentRepository appointments, DoctorDirectory doctors, DepartmentDirectory departments,
                    BranchDirectory branches, PlatformSettings settings, JdbcClient jdbc, Clock clock) {
        this.appointments = appointments;
        this.doctors = doctors;
        this.departments = departments;
        this.branches = branches;
        this.settings = settings;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Everything a booking needs to agree on: the doctor works in the department that offers this visit type. */
    record Service(DoctorInfo doctor, VisitType type, ZoneId zone) {

        Appointment.Place place() {
            return new Appointment.Place(doctor.branchId(), doctor.departmentId(), doctor.id());
        }

        Duration length() {
            return Duration.ofMinutes(type.durationMinutes());
        }
    }

    Service service(UUID doctorId, UUID consultationTypeId) {
        DoctorInfo doctor = doctors.find(doctorId).filter(DoctorInfo::active).orElseThrow(BookingCalendar::notFound);
        VisitType type = departments.visitType(consultationTypeId).filter(VisitType::active)
                .filter(t -> t.departmentId().equals(doctor.departmentId())).orElseThrow(BookingCalendar::notFound);
        departments.find(doctor.departmentId()).filter(DepartmentInfo::active).orElseThrow(BookingCalendar::notFound);
        BranchInfo branch = branches.find(doctor.branchId()).filter(BranchInfo::active)
                .orElseThrow(BookingCalendar::notFound);
        return new Service(doctor, type, branch.zone());
    }

    List<Slot> freeSlots(Service service, LocalDate date) {
        LocalDate today = LocalDate.now(clock.withZone(service.zone()));
        if (date.isBefore(today) || date.isAfter(today.plusDays(settings.current().bookingHorizonDays()))) {
            return List.of();
        }
        return calculator(service.doctor().id(), date, service.zone()).free(service.length(), clock.instant());
    }

    /**
     * Saves an appointment after checking that its time is free. Bookings for one doctor and day run one after the
     * other, so the loser of a race gets a clear answer; the exclusion constraints hold even without this lock.
     */
    Appointment place(Service service, Appointment appointment) {
        LocalDate date = LocalDate.ofInstant(appointment.getStartsAt(), service.zone());
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))")
                .param(service.doctor().id() + "/" + date).query((row, index) -> 0).single();
        LocalDate today = LocalDate.now(clock.withZone(service.zone()));
        boolean bookable = appointment.getStartsAt().isAfter(clock.instant())
                && !date.isAfter(today.plusDays(settings.current().bookingHorizonDays()))
                && calculator(service.doctor().id(), date, service.zone())
                        .isFree(appointment.getStartsAt(), service.length());
        if (!bookable) {
            throw new BusinessException(ErrorCode.SLOT_UNAVAILABLE);
        }
        return save(appointment);
    }

    /** Tells the two kinds of overlap apart, because the person can fix one of them. */
    Appointment save(Appointment appointment) {
        try {
            return appointments.saveAndFlush(appointment);
        } catch (DataIntegrityViolationException ex) {
            switch (Constraints.violated(ex)) {
                case "appointment_doctor_free" -> throw new BusinessException(ErrorCode.SLOT_UNAVAILABLE);
                case "appointment_patient_free" -> throw new BusinessException(ErrorCode.PATIENT_TIME_CONFLICT);
                default -> throw ex;
            }
        }
    }

    SlotCalculator calculator(UUID doctorId, LocalDate date, ZoneId zone) {
        List<Slot> taken = appointments.findTaken(doctorId, date.atStartOfDay(zone).toInstant(),
                        date.plusDays(1).atStartOfDay(zone).toInstant()).stream()
                .map(a -> new Slot(a.getStartsAt(), a.getEndsAt())).toList();
        return new SlotCalculator(doctors.workingPeriods(doctorId, date, date), taken);
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }
}
