package com.queueless.appointment.application;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import com.queueless.appointment.domain.Appointment;
import com.queueless.appointment.persistence.AppointmentRepository;
import com.queueless.department.api.DepartmentDirectory;
import com.queueless.department.api.DepartmentDirectory.DepartmentInfo;
import com.queueless.notification.api.NotificationType;
import com.queueless.organization.api.EachHospital;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Marks booked patients who did not check in as no-shows, after the time each department allows. */
@Component
public class MissedVisits {

    private final AppointmentRepository appointments;
    private final DepartmentDirectory departments;
    private final AppointmentNotices notices;
    private final EachHospital hospitals;
    private final TransactionTemplate transaction;
    private final Clock clock;

    MissedVisits(AppointmentRepository appointments, DepartmentDirectory departments, AppointmentNotices notices,
                 EachHospital hospitals, TransactionTemplate transaction, Clock clock) {
        this.appointments = appointments;
        this.departments = departments;
        this.notices = notices;
        this.hospitals = hospitals;
        this.transaction = transaction;
        this.clock = clock;
    }

    @Scheduled(initialDelay = 45_000, fixedDelay = 60_000)
    public void markMissed() {
        hospitals.run("no-shows", organizationId -> transaction.executeWithoutResult(status -> {
            for (DepartmentInfo department : departments.all()) {
                for (UUID id : appointments.lockMissed(department.id(),
                        clock.instant().minus(Duration.ofMinutes(department.noShowAfterMinutes())))) {
                    Appointment appointment = appointments.findInTenant(id).orElseThrow();
                    appointment.markNoShow();
                    notices.tell(appointment, NotificationType.APPOINTMENT_MISSED);
                }
            }
        }));
    }
}
