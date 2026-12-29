package com.queueless.doctor.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.auth.api.Accounts;
import com.queueless.branch.api.BranchDirectory;
import com.queueless.department.api.DepartmentDirectory;
import com.queueless.department.api.DepartmentDirectory.DepartmentInfo;
import com.queueless.doctor.api.DoctorDirectory;
import com.queueless.doctor.api.DoctorUnavailable;
import com.queueless.doctor.domain.Doctor;
import com.queueless.doctor.domain.DoctorSchedule;
import com.queueless.doctor.domain.DoctorTimeOff;
import com.queueless.doctor.domain.WorkingHours;
import com.queueless.doctor.persistence.DoctorRepository;
import com.queueless.doctor.persistence.DoctorScheduleRepository;
import com.queueless.doctor.persistence.DoctorTimeOffRepository;
import com.queueless.organization.api.OrganizationDirectory;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class DoctorService implements DoctorDirectory {

    private static final String ROLE = "DOCTOR";

    private final DoctorRepository doctors;
    private final DoctorScheduleRepository schedules;
    private final DoctorTimeOffRepository timeOff;
    private final DepartmentDirectory departments;
    private final BranchDirectory branches;
    private final OrganizationDirectory organizations;
    private final Accounts accounts;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    DoctorService(DoctorRepository doctors, DoctorScheduleRepository schedules, DoctorTimeOffRepository timeOff,
                  DepartmentDirectory departments, BranchDirectory branches, OrganizationDirectory organizations,
                  Accounts accounts, AuditRecorder audit, ApplicationEventPublisher events, Clock clock) {
        this.doctors = doctors;
        this.schedules = schedules;
        this.timeOff = timeOff;
        this.departments = departments;
        this.branches = branches;
        this.organizations = organizations;
        this.accounts = accounts;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    public record Shift(int weekday, LocalTime starts, LocalTime ends, int walkInShare) {
    }

    public enum Presence { WORKING, BREAK, OFF }

    /** {@code until} is when the present state ends. It is empty when the doctor does not work again today. */
    public record Today(Doctor doctor, Presence presence, Instant until, List<WorkingPeriod> periods) {
    }

    @PreAuthorize("hasAuthority('SETUP_VIEW')")
    public List<Doctor> list(CurrentUser user) {
        Map<UUID, DepartmentInfo> byId = departmentsById();
        return doctors.findAllByOrderByDisplayName().stream()
                .filter(doctor -> user.coversBranch(byId.get(doctor.getDepartmentId()).branchId())).toList();
    }

    @Transactional
    @PreAuthorize("hasAuthority('HOSPITAL_SETUP')")
    public Doctor create(CurrentUser user, String email, String fullName, String phone, UUID departmentId,
                         String displayName, String registrationNo) {
        DepartmentInfo department = activeDepartment(departmentId);
        String hospital = organizations.activeNames(Set.of(user.organizationId())).get(user.organizationId());
        UUID account = accounts.findOrInvite(email, fullName, phone, hospital);
        if (doctors.findByUserId(account).isPresent()) {
            throw new BusinessException(ErrorCode.ALREADY_EXISTS, "This person is already a doctor here.");
        }
        Doctor saved = doctors.saveAndFlush(new Doctor(account, departmentId, displayName, registrationNo));
        accounts.grant(account, ROLE, user.organizationId(), department.branchId());
        audit.record(user.userId(), "DOCTOR_ADDED", "DOCTOR", saved.getId());
        return saved;
    }

    /** The role follows the profile: a move changes its branch, and deactivating removes it at once. */
    @Transactional
    @PreAuthorize("hasAuthority('HOSPITAL_SETUP')")
    public Doctor update(CurrentUser user, UUID id, UUID departmentId, String displayName, String registrationNo,
                         boolean active, int version) {
        Doctor doctor = doctors.findInTenant(id).orElseThrow(DoctorService::notFound);
        if (doctor.getVersion() != version) {
            throw new BusinessException(ErrorCode.STALE_VERSION);
        }
        DepartmentInfo department = activeDepartment(departmentId);
        doctor.edit(departmentId, displayName, registrationNo, active);
        doctors.saveAndFlush(doctor);
        accounts.revoke(doctor.getUserId(), ROLE, user.organizationId());
        if (active) {
            accounts.grant(doctor.getUserId(), ROLE, user.organizationId(), department.branchId());
        }
        audit.record(user.userId(), "DOCTOR_CHANGED", "DOCTOR", id);
        return doctor;
    }

    @PreAuthorize("hasAuthority('SETUP_VIEW')")
    public List<DoctorSchedule> schedule(CurrentUser user, UUID id) {
        return schedules.findByDoctorIdOrderByWeekdayAscStartsAsc(visible(user, id).id());
    }

    @Transactional
    @PreAuthorize("hasAuthority('HOSPITAL_SETUP')")
    public List<DoctorSchedule> replaceSchedule(CurrentUser user, UUID id, List<Shift> shifts) {
        visible(user, id);
        for (Shift shift : shifts) {
            boolean clash = shifts.stream().anyMatch(other -> other != shift && other.weekday() == shift.weekday()
                    && other.starts().isBefore(shift.ends()) && shift.starts().isBefore(other.ends()));
            if (clash || !shift.ends().isAfter(shift.starts())) {
                throw new BusinessException(ErrorCode.RULE_VIOLATED,
                        "Working periods must end after they start and must not overlap.");
            }
        }
        schedules.clear(id);
        shifts.forEach(s -> schedules.save(new DoctorSchedule(id, s.weekday(), s.starts(), s.ends(), s.walkInShare())));
        schedules.flush();
        audit.record(user.userId(), "DOCTOR_SCHEDULE_CHANGED", "DOCTOR", id);
        return schedules.findByDoctorIdOrderByWeekdayAscStartsAsc(id);
    }

    @PreAuthorize("hasAuthority('SETUP_VIEW')")
    public List<DoctorTimeOff> timeOff(CurrentUser user, UUID id) {
        return timeOff.findByDoctorIdAndEndsAtAfterOrderByStartsAt(visible(user, id).id(), clock.instant());
    }

    /** Appointments inside the time off are kept. Their patients are told, and reception moves them. */
    @Transactional
    @PreAuthorize("hasAnyAuthority('STAFF_MANAGE', 'SCHEDULE_OWN')")
    public DoctorTimeOff addTimeOff(CurrentUser user, UUID id, Instant from, Instant to, String reason) {
        checkMayPlan(user, id);
        if (!to.isAfter(from) || !to.isAfter(clock.instant())) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "Time off must end after it starts, and in the future.");
        }
        DoctorTimeOff saved = timeOff.saveAndFlush(new DoctorTimeOff(id, from, to, reason));
        audit.record(user.userId(), "TIME_OFF_ADDED", "DOCTOR", id);
        events.publishEvent(new DoctorUnavailable(id, from, to));
        return saved;
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('STAFF_MANAGE', 'SCHEDULE_OWN')")
    public void removeTimeOff(CurrentUser user, UUID id, UUID timeOffId) {
        checkMayPlan(user, id);
        timeOff.delete(timeOff.findOfDoctor(timeOffId, id).orElseThrow(DoctorService::notFound));
        audit.record(user.userId(), "TIME_OFF_REMOVED", "DOCTOR", id);
    }

    @PreAuthorize("hasAuthority('SETUP_VIEW')")
    public List<Today> today(CurrentUser user) {
        Instant now = clock.instant();
        return list(user).stream().filter(Doctor::isActive).map(doctor -> {
            LocalDate date = LocalDate.ofInstant(now, zoneOf(doctor.getDepartmentId()));
            List<WorkingPeriod> periods = workingPeriods(doctor.getId(), date, date);
            Optional<WorkingPeriod> current = periods.stream()
                    .filter(p -> !p.start().isAfter(now) && p.end().isAfter(now)).findFirst();
            Optional<WorkingPeriod> next = periods.stream().filter(p -> p.start().isAfter(now)).findFirst();
            Presence presence = current.isPresent() ? Presence.WORKING
                    : next.isPresent() ? Presence.BREAK : Presence.OFF;
            return new Today(doctor, presence,
                    current.map(WorkingPeriod::end).or(() -> next.map(WorkingPeriod::start)).orElse(null), periods);
        }).toList();
    }

    @Override
    public List<DoctorInfo> all() {
        Map<UUID, DepartmentInfo> byId = departmentsById();
        return doctors.findAllByOrderByDisplayName().stream()
                .map(doctor -> info(doctor, byId.get(doctor.getDepartmentId()).branchId())).toList();
    }

    @Override
    public Optional<DoctorInfo> find(UUID doctorId) {
        return doctors.findInTenant(doctorId).map(this::info);
    }

    @Override
    public Optional<DoctorInfo> ofUser(UUID userId) {
        return doctors.findByUserId(userId).map(this::info);
    }

    @Override
    public List<WorkingPeriod> workingPeriods(UUID doctorId, LocalDate from, LocalDate to) {
        DoctorInfo doctor = find(doctorId).orElseThrow(DoctorService::notFound);
        ZoneId zone = zoneOf(doctor.departmentId());
        return WorkingHours.on(branches.openings(doctor.branchId(), from, to),
                schedules.findByDoctorIdOrderByWeekdayAscStartsAsc(doctorId),
                timeOff.findByDoctorIdAndEndsAtAfterOrderByStartsAt(doctorId, from.atStartOfDay(zone).toInstant()), zone);
    }

    private DoctorInfo visible(CurrentUser user, UUID id) {
        return find(id).filter(doctor -> user.coversBranch(doctor.branchId())).orElseThrow(DoctorService::notFound);
    }

    private void checkMayPlan(CurrentUser user, UUID id) {
        DoctorInfo doctor = visible(user, id);
        if (!user.may("STAFF_MANAGE") && !doctor.userId().equals(user.userId())) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
    }

    private DepartmentInfo activeDepartment(UUID id) {
        return departments.find(id).filter(DepartmentInfo::active).orElseThrow(DoctorService::notFound);
    }

    private ZoneId zoneOf(UUID departmentId) {
        return branches.find(departments.find(departmentId).orElseThrow().branchId()).orElseThrow().zone();
    }

    private Map<UUID, DepartmentInfo> departmentsById() {
        return departments.all().stream().collect(Collectors.toMap(DepartmentInfo::id, Function.identity()));
    }

    private DoctorInfo info(Doctor doctor) {
        return info(doctor, departments.find(doctor.getDepartmentId()).orElseThrow().branchId());
    }

    private static DoctorInfo info(Doctor doctor, UUID branchId) {
        return new DoctorInfo(doctor.getId(), doctor.getUserId(), doctor.getDepartmentId(), branchId,
                doctor.getDisplayName(), doctor.isActive());
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }
}
