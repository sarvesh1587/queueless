package com.queueless.appointment.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.queueless.appointment.application.BookingCalendar.Service;
import com.queueless.appointment.domain.Appointment;
import com.queueless.appointment.domain.Appointment.Status;
import com.queueless.appointment.persistence.AppointmentRepository;
import com.queueless.audit.api.AuditRecorder;
import com.queueless.branch.api.BranchDirectory;
import com.queueless.department.api.DepartmentDirectory;
import com.queueless.department.api.DepartmentDirectory.DepartmentInfo;
import com.queueless.department.api.DepartmentDirectory.VisitType;
import com.queueless.doctor.api.DoctorDirectory;
import com.queueless.doctor.api.DoctorDirectory.DoctorInfo;
import com.queueless.notification.api.NotificationType;
import com.queueless.organization.api.EachHospital;
import com.queueless.organization.api.PlatformSettings;
import com.queueless.patient.api.PatientDirectory;
import com.queueless.patient.api.PatientDirectory.PatientInfo;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.messaging.Event;
import com.queueless.shared.messaging.EventConsumer;
import com.queueless.shared.messaging.Outbox;
import com.queueless.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Offers a freed time to the people waiting for one, longest waiting first. The time is held as an appointment with
 * the status OFFERED, under the same database rules as a booking, so it cannot be given away twice. If the offer is
 * declined or runs out, the time goes to the next person.
 */
@Component
public class WaitlistService implements EventConsumer {

    private static final String MANAGE = "hasAuthority('APPOINTMENT_MANAGE')";
    private static final String SELF = "hasAuthority('PATIENT_SELF')";

    private final AppointmentRepository appointments;
    private final BookingCalendar calendar;
    private final AppointmentNotices notices;
    private final PatientDirectory patients;
    private final DoctorDirectory doctors;
    private final DepartmentDirectory departments;
    private final BranchDirectory branches;
    private final PlatformSettings settings;
    private final EachHospital hospitals;
    private final TransactionTemplate transaction;
    private final Outbox outbox;
    private final AuditRecorder audit;
    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final Clock clock;

    WaitlistService(AppointmentRepository appointments, BookingCalendar calendar, AppointmentNotices notices,
                    PatientDirectory patients, DoctorDirectory doctors, DepartmentDirectory departments,
                    BranchDirectory branches, PlatformSettings settings, EachHospital hospitals,
                    TransactionTemplate transaction, Outbox outbox, AuditRecorder audit, JdbcClient jdbc,
                    JsonMapper json, Clock clock) {
        this.appointments = appointments;
        this.calendar = calendar;
        this.notices = notices;
        this.patients = patients;
        this.doctors = doctors;
        this.departments = departments;
        this.branches = branches;
        this.settings = settings;
        this.hospitals = hospitals;
        this.transaction = transaction;
        this.outbox = outbox;
        this.audit = audit;
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
    }

    @Schema(name = "WaitlistEntry", requiredProperties = {"id", "patientId", "patientName", "departmentId", "departmentName",
        "consultationTypeId", "visitType", "dateFrom", "dateTo", "offered", "createdAt"})
    public record Entry(UUID id, UUID patientId, String patientName, UUID departmentId, String departmentName,
                        UUID doctorId, String doctorName, UUID consultationTypeId, String visitType, LocalDate dateFrom,
                        LocalDate dateTo, boolean offered, Instant createdAt) {
    }

    private record Row(UUID id, UUID patientId, UUID departmentId, UUID doctorId, UUID consultationTypeId,
                       LocalDate dateFrom, LocalDate dateTo, boolean offered, Instant createdAt) {
    }

    private List<Row> rows(String condition, Object... params) {
        return jdbc.sql("""
                SELECT e.id, e.patient_id, e.department_id, e.doctor_id, e.consultation_type_id, e.date_from, e.date_to,
                       EXISTS (SELECT 1 FROM waitlist_offer o WHERE o.entry_id = e.id AND o.outcome = 'OPEN') AS offered,
                       e.created_at
                FROM waitlist_entry e WHERE e.status = 'ACTIVE' AND """ + " " + condition + " ORDER BY e.created_at, e.id")
                .params(List.of(params)).query((rs, i) -> new Row(rs.getObject("id", UUID.class),
                        rs.getObject("patient_id", UUID.class), rs.getObject("department_id", UUID.class),
                        rs.getObject("doctor_id", UUID.class), rs.getObject("consultation_type_id", UUID.class),
                        rs.getObject("date_from", LocalDate.class), rs.getObject("date_to", LocalDate.class),
                        rs.getBoolean("offered"), rs.getTimestamp("created_at").toInstant())).list();
    }

    private List<Entry> describe(List<Row> rows) {
        var people = patients.findAll(rows.stream().map(Row::patientId).toList());
        return rows.stream().map(row -> new Entry(row.id(), row.patientId(), people.get(row.patientId()).fullName(),
                row.departmentId(), departments.find(row.departmentId()).map(DepartmentInfo::name).orElseThrow(),
                row.doctorId(), row.doctorId() == null ? null
                        : doctors.find(row.doctorId()).map(DoctorInfo::name).orElseThrow(),
                row.consultationTypeId(), departments.visitType(row.consultationTypeId()).map(VisitType::name).orElseThrow(),
                row.dateFrom(), row.dateTo(), row.offered(), row.createdAt())).toList();
    }

    @Transactional(readOnly = true)
    @PreAuthorize(SELF)
    public List<Entry> mine(CurrentUser user) {
        return describe(rows("e.patient_id = ?", self(user).id()));
    }

    @Transactional(readOnly = true)
    @PreAuthorize(MANAGE)
    public List<Entry> ofBranch(CurrentUser user, UUID branchId) {
        if (!user.coversBranch(branchId)) {
            throw notFound();
        }
        return describe(rows("e.department_id IN (SELECT id FROM department WHERE branch_id = ?)", branchId));
    }

    /** A patient always joins for themselves. Staff name the patient. */
    @Transactional
    @PreAuthorize("hasAnyAuthority('APPOINTMENT_MANAGE', 'PATIENT_SELF')")
    public UUID join(CurrentUser user, UUID patientId, UUID consultationTypeId, UUID doctorId, LocalDate from,
                     LocalDate to) {
        PatientInfo patient = user.may("APPOINTMENT_MANAGE") ? patients.find(patientId)
                .orElseThrow(WaitlistService::notFound) : self(user);
        VisitType type = departments.visitType(consultationTypeId).filter(VisitType::active)
                .orElseThrow(WaitlistService::notFound);
        DepartmentInfo department = departments.find(type.departmentId()).filter(DepartmentInfo::active)
                .filter(d -> user.coversBranch(d.branchId())).orElseThrow(WaitlistService::notFound);
        if (doctorId != null) {
            doctors.find(doctorId).filter(DoctorInfo::active).filter(d -> d.departmentId().equals(department.id()))
                    .orElseThrow(WaitlistService::notFound);
        }
        LocalDate today = LocalDate.now(clock.withZone(branches.find(department.branchId()).orElseThrow().zone()));
        if (to.isBefore(from) || to.isBefore(today)
                || to.isAfter(today.plusDays(settings.current().bookingHorizonDays()))) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "Choose a period that is open for booking.");
        }
        UUID id = jdbc.sql("""
                INSERT INTO waitlist_entry (organization_id, patient_id, department_id, doctor_id, consultation_type_id,
                                            date_from, date_to, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING RETURNING id
                """).params(user.organizationId(), patient.id(), department.id(), doctorId, consultationTypeId, from, to,
                clock.instant().atOffset(ZoneOffset.UTC)).query(UUID.class).optional()
                .orElseThrow(() -> new BusinessException(ErrorCode.ALREADY_EXISTS,
                        "This patient is already on the waitlist of this department."));
        audit.record(user.userId(), "WAITLIST_JOINED", "WAITLIST", id);
        return id;
    }

    /** An open offer ends with it, and its time goes to the next person. */
    @Transactional
    @PreAuthorize("hasAnyAuthority('APPOINTMENT_MANAGE', 'PATIENT_SELF')")
    public void leave(CurrentUser user, UUID id) {
        Row row = rows("e.id = ?", id).stream().findFirst().orElseThrow(WaitlistService::notFound);
        boolean allowed = user.may("PATIENT_SELF") ? row.patientId().equals(self(user).id())
                : user.coversBranch(departments.find(row.departmentId()).orElseThrow().branchId());
        if (!allowed) {
            throw notFound();
        }
        jdbc.sql("SELECT appointment_id FROM waitlist_offer WHERE entry_id = ? AND outcome = 'OPEN'").param(id)
                .query(UUID.class).optional().flatMap(appointments::findForUpdate)
                .filter(offer -> offer.getStatus() == Status.OFFERED).ifPresent(offer -> end(offer, "DECLINED"));
        finish(id, "CANCELLED");
        audit.record(user.userId(), "WAITLIST_LEFT", "WAITLIST", id);
    }

    @Transactional
    @PreAuthorize(SELF)
    public void accept(CurrentUser user, UUID appointmentId) {
        Appointment offer = offerOf(user, appointmentId);
        if (!offer.getOfferExpiresAt().isAfter(clock.instant())) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "This offer has run out.");
        }
        offer.acceptOffer(user.userId());
        appointments.saveAndFlush(offer);
        UUID entry = close(appointmentId, "ACCEPTED");
        finish(entry, "FULFILLED");
        notices.tell(offer, NotificationType.APPOINTMENT_BOOKED);
        audit.record(user.userId(), "OFFER_ACCEPTED", "APPOINTMENT", appointmentId);
    }

    /** The person stays on the waitlist for other times. */
    @Transactional
    @PreAuthorize(SELF)
    public void decline(CurrentUser user, UUID appointmentId) {
        end(offerOf(user, appointmentId), "DECLINED");
        audit.record(user.userId(), "OFFER_DECLINED", "APPOINTMENT", appointmentId);
    }

    private Appointment offerOf(CurrentUser user, UUID appointmentId) {
        return appointments.findForUpdate(appointmentId).filter(a -> a.getPatientId().equals(self(user).id()))
                .filter(a -> a.getOfferExpiresAt() != null && a.getStatus() == Status.OFFERED)
                .orElseThrow(WaitlistService::notFound);
    }

    private void end(Appointment offer, String outcome) {
        offer.cancel(outcome.equals("EXPIRED") ? "Offer ran out" : "Offer declined");
        appointments.saveAndFlush(offer);
        close(offer.getId(), outcome);
        freed(offer);
    }

    private UUID close(UUID appointmentId, String outcome) {
        return jdbc.sql("""
                UPDATE waitlist_offer SET outcome = ?, updated_at = now() WHERE appointment_id = ? RETURNING entry_id
                """).params(outcome, appointmentId).query(UUID.class).single();
    }

    private void finish(UUID entryId, String status) {
        jdbc.sql("UPDATE waitlist_entry SET status = ?, version = version + 1, updated_at = now() WHERE id = ?")
                .params(status, entryId).update();
    }

    /** Call when a time that others could use becomes free. */
    void freed(Appointment appointment) {
        outbox.add(SlotFreed.TYPE, new SlotFreed(appointment.getDoctorId(), appointment.getStartsAt(),
                appointment.getEndsAt()));
    }

    @Override
    public String name() {
        return "waitlist";
    }

    @Override
    public Set<String> types() {
        return Set.of(SlotFreed.TYPE);
    }

    @Override
    public void handle(Event event, boolean lastAttempt) {
        SlotFreed slot = json.treeToValue(event.payload(), SlotFreed.class);
        Optional<DoctorInfo> doctor = doctors.find(slot.doctorId()).filter(DoctorInfo::active);
        Instant expires = clock.instant().plus(settings.current().offerTime());
        // An offer that could only be accepted after the visit has begun helps nobody.
        if (doctor.isEmpty() || !slot.start().isAfter(expires)) {
            return;
        }
        ZoneId zone = branches.find(doctor.get().branchId()).orElseThrow().zone();
        LocalDate date = LocalDate.ofInstant(slot.start(), zone);
        List<Row> candidates = rows("""
                e.department_id = ? AND (e.doctor_id IS NULL OR e.doctor_id = ?) AND ? BETWEEN e.date_from AND e.date_to
                AND NOT EXISTS (SELECT 1 FROM waitlist_offer o WHERE o.entry_id = e.id AND o.outcome = 'OPEN')
                AND NOT EXISTS (SELECT 1 FROM waitlist_offer o JOIN appointment a ON a.id = o.appointment_id
                                WHERE o.entry_id = e.id AND a.doctor_id = ? AND a.starts_at = ?)
                """, doctor.get().departmentId(), slot.doctorId(), date, slot.doctorId(),
                slot.start().atOffset(ZoneOffset.UTC));
        for (Row candidate : candidates) {
            if (offer(event.organizationId(), candidate, slot, expires)) {
                return;
            }
        }
    }

    private boolean offer(UUID organizationId, Row candidate, SlotFreed slot, Instant expires) {
        VisitType type = departments.visitType(candidate.consultationTypeId()).orElseThrow();
        Instant end = slot.start().plus(Duration.ofMinutes(type.durationMinutes()));
        if (!type.active() || end.isAfter(slot.end()) || appointments.isPatientTaken(candidate.patientId(), slot.start(), end)) {
            return false;
        }
        Service service = calendar.service(slot.doctorId(), candidate.consultationTypeId());
        Appointment saved;
        try {
            saved = calendar.place(service, Appointment.offer(service.place(), candidate.patientId(),
                    candidate.consultationTypeId(), slot.start(), end, expires));
        } catch (BusinessException ex) {
            // Someone booked it in the meantime, or the doctor is away.
            return ex.code() == ErrorCode.SLOT_UNAVAILABLE;
        }
        jdbc.sql("INSERT INTO waitlist_offer (organization_id, entry_id, appointment_id) VALUES (?, ?, ?)")
                .params(organizationId, candidate.id(), saved.getId()).update();
        notices.tell(saved, NotificationType.SLOT_OFFERED);
        return true;
    }

    @Scheduled(initialDelay = 30_000, fixedDelay = 30_000)
    public void endOldOffers() {
        hospitals.run("waitlist", organizationId -> transaction.executeWithoutResult(status -> {
            for (UUID id : appointments.lockExpiredOffers(clock.instant())) {
                end(appointments.findInTenant(id).orElseThrow(), "EXPIRED");
            }
            jdbc.sql("UPDATE waitlist_entry SET status = 'EXPIRED', updated_at = now() WHERE status = 'ACTIVE' AND date_to < ?")
                    .param(LocalDate.now(clock).minusDays(1)).update();
        }));
    }

    private PatientInfo self(CurrentUser user) {
        return patients.ofUser(user.userId()).orElseThrow(WaitlistService::notFound);
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }
}
