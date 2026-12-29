package com.queueless.appointment.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.queueless.appointment.application.AppointmentView.Action;
import com.queueless.appointment.application.BookingCalendar.Service;
import com.queueless.appointment.domain.Appointment;
import com.queueless.appointment.domain.Appointment.Status;
import com.queueless.appointment.domain.SlotCalculator;
import com.queueless.appointment.domain.SlotCalculator.Slot;
import com.queueless.appointment.persistence.AppointmentRepository;
import com.queueless.audit.api.AuditRecorder;
import com.queueless.branch.api.BranchDirectory;
import com.queueless.branch.api.BranchDirectory.BranchInfo;
import com.queueless.department.api.DepartmentDirectory;
import com.queueless.department.api.DepartmentDirectory.DepartmentInfo;
import com.queueless.department.api.DepartmentDirectory.VisitType;
import com.queueless.doctor.api.DoctorDirectory;
import com.queueless.doctor.api.DoctorDirectory.DoctorInfo;
import com.queueless.notification.api.NotificationType;
import com.queueless.patient.api.PatientDirectory;
import com.queueless.patient.api.PatientDirectory.PatientInfo;
import com.queueless.queue.api.CheckIns;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import com.queueless.shared.security.RateLimiter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;

@org.springframework.stereotype.Service
@Transactional
public class AppointmentService {

    private static final String MANAGE_OR_SELF = "hasAnyAuthority('APPOINTMENT_MANAGE', 'PATIENT_SELF')";

    private final AppointmentRepository appointments;
    private final BookingCalendar calendar;
    private final PatientDirectory patients;
    private final DoctorDirectory doctors;
    private final DepartmentDirectory departments;
    private final BranchDirectory branches;
    private final CheckIns line;
    private final AppointmentNotices notices;
    private final WaitlistService waitlist;
    private final AuditRecorder audit;
    private final RateLimiter limiter;
    private final Clock clock;

    AppointmentService(AppointmentRepository appointments, BookingCalendar calendar, PatientDirectory patients,
                       DoctorDirectory doctors, DepartmentDirectory departments, BranchDirectory branches,
                       CheckIns line, AppointmentNotices notices, WaitlistService waitlist, AuditRecorder audit,
                       RateLimiter limiter, Clock clock) {
        this.appointments = appointments;
        this.calendar = calendar;
        this.patients = patients;
        this.doctors = doctors;
        this.departments = departments;
        this.branches = branches;
        this.line = line;
        this.notices = notices;
        this.waitlist = waitlist;
        this.audit = audit;
        this.limiter = limiter;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    @PreAuthorize(MANAGE_OR_SELF)
    public List<Slot> slots(UUID doctorId, UUID consultationTypeId, LocalDate date) {
        return calendar.freeSlots(calendar.service(doctorId, consultationTypeId), date);
    }

    /** A patient always books for themselves, whatever ID they send. Staff name the patient. */
    @PreAuthorize(MANAGE_OR_SELF)
    public AppointmentView book(CurrentUser user, UUID patientId, UUID doctorId, UUID consultationTypeId, Instant start) {
        PatientInfo patient = user.may("APPOINTMENT_MANAGE")
                ? patients.find(patientId).orElseThrow(AppointmentService::notFound) : self(user);
        limitSelfService(user);
        Service service = calendar.service(doctorId, consultationTypeId);
        checkBranch(user, service.doctor().branchId());
        Appointment saved = calendar.place(service, new Appointment(service.place(), patient.id(), consultationTypeId,
                start, start.plus(service.length()), user.userId()));
        audit.record(user.userId(), "APPOINTMENT_BOOKED", "APPOINTMENT", saved.getId());
        notices.tell(saved, NotificationType.APPOINTMENT_BOOKED);
        return view(user, saved);
    }

    @PreAuthorize(MANAGE_OR_SELF)
    public AppointmentView confirm(CurrentUser user, UUID id) {
        Appointment appointment = locked(user, id);
        appointment.confirm();
        return saved(user, appointment, "APPOINTMENT_CONFIRMED");
    }

    @PreAuthorize(MANAGE_OR_SELF)
    public AppointmentView cancel(CurrentUser user, UUID id, String reason) {
        Appointment appointment = locked(user, id);
        checkBookedByNow(appointment);
        appointment.cancel(reason);
        notices.tell(appointment, NotificationType.APPOINTMENT_CANCELLED);
        waitlist.freed(appointment);
        return saved(user, appointment, "APPOINTMENT_CANCELLED");
    }

    /** The old time is given up and the new one taken in one transaction, so a failure leaves the old one booked. */
    @PreAuthorize(MANAGE_OR_SELF)
    public AppointmentView reschedule(CurrentUser user, UUID id, UUID doctorId, Instant start) {
        limitSelfService(user);
        Appointment old = locked(user, id);
        checkBookedByNow(old);
        Service service = calendar.service(doctorId == null ? old.getDoctorId() : doctorId, old.getConsultationTypeId());
        checkBranch(user, service.doctor().branchId());
        Appointment replacement = old.moveTo(service.place(), start, start.plus(service.length()), user.userId());
        appointments.saveAndFlush(old);
        Appointment saved = calendar.place(service, replacement);
        audit.record(user.userId(), "APPOINTMENT_RESCHEDULED", "APPOINTMENT", saved.getId());
        notices.tell(saved, NotificationType.APPOINTMENT_MOVED);
        waitlist.freed(old);
        return view(user, saved);
    }

    /** The appointment and the token change together or not at all. */
    @PreAuthorize("hasAuthority('APPOINTMENT_MANAGE')")
    public AppointmentView checkIn(CurrentUser user, UUID id) {
        Appointment appointment = locked(user, id);
        ZoneId zone = branches.find(appointment.getBranchId()).orElseThrow().zone();
        Instant now = clock.instant();
        if (!LocalDate.ofInstant(appointment.getStartsAt(), zone).equals(LocalDate.ofInstant(now, zone))) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "Patients can check in only on the day of the visit.");
        }
        appointment.checkIn(now);
        appointments.saveAndFlush(appointment);
        line.arrive(user.userId(), new CheckIns.BookedVisit(id, appointment.getPatientId(), appointment.getDoctorId(),
                appointment.getDepartmentId(), appointment.getConsultationTypeId(), appointment.getStartsAt()));
        return saved(user, appointment, "APPOINTMENT_CHECKED_IN");
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyAuthority('APPOINTMENT_VIEW', 'PATIENT_SELF')")
    public AppointmentView get(CurrentUser user, UUID id) {
        return view(user, appointments.findInTenant(id).filter(a -> mayOpen(user, a))
                .orElseThrow(AppointmentService::notFound));
    }

    /** One branch on one day. A doctor sees only their own appointments. */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('APPOINTMENT_VIEW')")
    public List<AppointmentView> ofDay(CurrentUser user, UUID branchId, LocalDate date, UUID doctorId) {
        BranchInfo branch = branches.find(branchId).filter(b -> user.coversBranch(b.id()))
                .orElseThrow(AppointmentService::notFound);
        UUID onlyDoctor = isDoctor(user) ? ownDoctor(user) : doctorId;
        return views(user, appointments.findOfDay(branchId, date.atStartOfDay(branch.zone()).toInstant(),
                date.plusDays(1).atStartOfDay(branch.zone()).toInstant(), onlyDoctor));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PATIENT_SELF')")
    public List<AppointmentView> mine(CurrentUser user) {
        return views(user, appointments.findOfPatient(self(user).id()));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PATIENT_VIEW')")
    public List<AppointmentView> ofPatient(CurrentUser user, UUID patientId) {
        patients.find(patientId).orElseThrow(AppointmentService::notFound);
        return views(user, appointments.findOfPatient(patientId));
    }

    private Appointment locked(CurrentUser user, UUID id) {
        return appointments.findForUpdate(id).filter(a -> mayOpen(user, a)).orElseThrow(AppointmentService::notFound);
    }

    private boolean mayOpen(CurrentUser user, Appointment appointment) {
        if (user.may("PATIENT_SELF")) {
            return self(user).id().equals(appointment.getPatientId());
        }
        return user.coversBranch(appointment.getBranchId())
                && (!isDoctor(user) || appointment.getDoctorId().equals(ownDoctor(user)));
    }

    private static boolean isDoctor(CurrentUser user) {
        return "DOCTOR".equals(user.role());
    }

    private UUID ownDoctor(CurrentUser user) {
        return doctors.ofUser(user.userId()).map(DoctorInfo::id).orElseThrow(AppointmentService::notFound);
    }

    private PatientInfo self(CurrentUser user) {
        return patients.ofUser(user.userId()).orElseThrow(AppointmentService::notFound);
    }

    private void limitSelfService(CurrentUser user) {
        if (user.may("PATIENT_SELF")) {
            limiter.acquire("booking:" + user.userId(), 10, Duration.ofHours(1));
        }
    }

    private static void checkBranch(CurrentUser user, UUID branchId) {
        if (!user.coversBranch(branchId)) {
            throw notFound();
        }
    }

    /** After check-in the token decides what happens, so the two can never disagree. */
    private static void checkBookedByNow(Appointment appointment) {
        if (appointment.getStatus() == Status.OFFERED) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "Accept or decline the offer first.");
        }
        if (appointment.getStatus() == Status.CHECKED_IN) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED,
                    "This patient has already checked in. Cancel the token instead.");
        }
    }

    private AppointmentView saved(CurrentUser user, Appointment appointment, String action) {
        appointments.saveAndFlush(appointment);
        audit.record(user.userId(), action, "APPOINTMENT", appointment.getId());
        return view(user, appointment);
    }

    private AppointmentView view(CurrentUser user, Appointment appointment) {
        return views(user, List.of(appointment)).getFirst();
    }

    private List<AppointmentView> views(CurrentUser user, List<Appointment> found) {
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, PatientInfo> people = patients.findAll(found.stream().map(Appointment::getPatientId).distinct().toList());
        Map<UUID, DoctorInfo> doctorsById = byId(doctors.all(), DoctorInfo::id);
        Map<UUID, DepartmentInfo> departmentsById = byId(departments.all(), DepartmentInfo::id);
        Map<UUID, BranchInfo> branchesById = byId(branches.all(), BranchInfo::id);
        Map<UUID, VisitType> types = byId(departments.visitTypes(), VisitType::id);
        Map<String, SlotCalculator> days = new HashMap<>();
        return found.stream().map(a -> {
            BranchInfo branch = branchesById.get(a.getBranchId());
            return new AppointmentView(a, people.get(a.getPatientId()), doctorsById.get(a.getDoctorId()).name(),
                    departmentsById.get(a.getDepartmentId()).name(), branch.name(), branch.zone().getId(),
                    types.get(a.getConsultationTypeId()).name(), isDoctorAway(a, branch.zone(), days),
                    actions(user, a, branch.zone()));
        }).toList();
    }

    /** True when the doctor's plans changed after the booking, so that reception can move the patient. */
    private boolean isDoctorAway(Appointment a, ZoneId zone, Map<String, SlotCalculator> days) {
        if (!a.canBecome(Status.RESCHEDULED) || a.getEndsAt().isBefore(clock.instant())) {
            return false;
        }
        LocalDate date = LocalDate.ofInstant(a.getStartsAt(), zone);
        return !days.computeIfAbsent(a.getDoctorId() + "/" + date, key -> new SlotCalculator(
                doctors.workingPeriods(a.getDoctorId(), date, date), List.of())).isCovered(a.getStartsAt(), a.getEndsAt());
    }

    private List<Action> actions(CurrentUser user, Appointment a, ZoneId zone) {
        List<Action> allowed = new ArrayList<>();
        boolean self = user.may("PATIENT_SELF");
        boolean desk = user.may("APPOINTMENT_MANAGE");
        if ((!self && !desk) || a.getStatus() == Status.CHECKED_IN) {
            return allowed;
        }
        if (a.getStatus() == Status.OFFERED) {
            return self ? List.of(Action.ACCEPT_OFFER, Action.DECLINE_OFFER) : allowed;
        }
        if (a.canBecome(Status.CONFIRMED)) {
            allowed.add(Action.CONFIRM);
        }
        if (a.canBecome(Status.RESCHEDULED)) {
            allowed.add(Action.RESCHEDULE);
            allowed.add(Action.CANCEL);
        }
        Instant now = clock.instant();
        if (desk && a.canBecome(Status.CHECKED_IN)
                && LocalDate.ofInstant(a.getStartsAt(), zone).equals(LocalDate.ofInstant(now, zone))) {
            allowed.add(Action.CHECK_IN);
        }
        return allowed;
    }

    private static <T> Map<UUID, T> byId(List<T> items, Function<T, UUID> id) {
        return items.stream().collect(Collectors.toMap(id, Function.identity()));
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }
}
