package com.queueless.appointment.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.queueless.appointment.domain.Appointment;
import com.queueless.appointment.persistence.AppointmentRepository;
import com.queueless.branch.api.BranchDirectory;
import com.queueless.branch.api.BranchDirectory.BranchInfo;
import com.queueless.doctor.api.DoctorDirectory;
import com.queueless.doctor.api.DoctorUnavailable;
import com.queueless.notification.api.NotificationType;
import com.queueless.notification.api.Notifications;
import com.queueless.organization.api.EachHospital;
import com.queueless.organization.api.PlatformSettings;
import com.queueless.shared.time.HumanTime;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Keeps patients informed about their appointments. */
@Component
public class AppointmentNotices {

    private final AppointmentRepository appointments;
    private final DoctorDirectory doctors;
    private final BranchDirectory branches;
    private final PlatformSettings settings;
    private final Notifications notifications;
    private final EachHospital hospitals;
    private final TransactionTemplate transaction;
    private final Clock clock;

    AppointmentNotices(AppointmentRepository appointments, DoctorDirectory doctors, BranchDirectory branches,
                       PlatformSettings settings, Notifications notifications, EachHospital hospitals,
                       TransactionTemplate transaction, Clock clock) {
        this.appointments = appointments;
        this.doctors = doctors;
        this.branches = branches;
        this.settings = settings;
        this.notifications = notifications;
        this.hospitals = hospitals;
        this.transaction = transaction;
        this.clock = clock;
    }

    void tell(Appointment appointment, NotificationType type) {
        BranchInfo branch = branches.find(appointment.getBranchId()).orElseThrow();
        ZoneId zone = branch.zone();
        Instant until = appointment.getOfferExpiresAt();
        notifications.toPatient(appointment.getPatientId(), type, Map.of(
                "doctor", doctors.find(appointment.getDoctorId()).orElseThrow().name(),
                "when", HumanTime.dayAndTime(appointment.getStartsAt(), zone),
                "branch", branch.name(),
                "until", until == null ? "" : HumanTime.time(until, zone)));
    }

    /** The booking stays until the patient or reception picks a new time. */
    @EventListener
    void doctorAway(DoctorUnavailable absence) {
        appointments.findTaken(absence.doctorId(), absence.from(), absence.to()).stream()
                .filter(a -> a.canBecome(Appointment.Status.RESCHEDULED) && a.getEndsAt().isAfter(clock.instant()))
                .forEach(a -> tell(a, NotificationType.DOCTOR_AWAY));
    }

    @Scheduled(initialDelay = 30_000, fixedDelay = 60_000)
    public void remind() {
        Duration lead = settings.current().reminderLead();
        hospitals.run("reminders", organizationId -> transaction.executeWithoutResult(status -> {
            Instant now = clock.instant();
            // Locked rows belong to another instance that is sending the same reminders.
            List<UUID> due = appointments.lockForReminder(now, now.plus(lead));
            for (UUID id : due) {
                Appointment appointment = appointments.findInTenant(id).orElseThrow();
                appointment.reminded(now);
                // Someone who booked for today a moment ago needs no reminder.
                if (appointment.getCreatedAt().isBefore(appointment.getStartsAt().minus(lead))) {
                    tell(appointment, NotificationType.APPOINTMENT_REMINDER);
                }
            }
        }));
    }
}
