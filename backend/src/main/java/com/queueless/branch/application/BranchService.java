package com.queueless.branch.application;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.branch.api.BranchDirectory;
import com.queueless.branch.domain.Branch;
import com.queueless.branch.domain.BranchHoliday;
import com.queueless.branch.domain.BranchHours;
import com.queueless.branch.persistence.BranchHolidayRepository;
import com.queueless.branch.persistence.BranchHoursRepository;
import com.queueless.branch.persistence.BranchRepository;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class BranchService implements BranchDirectory {

    private static final LocalTime DEFAULT_OPENS = LocalTime.of(9, 0);
    private static final LocalTime DEFAULT_CLOSES = LocalTime.of(18, 0);

    private final BranchRepository branches;
    private final BranchHoursRepository hours;
    private final BranchHolidayRepository holidays;
    private final AuditRecorder audit;

    BranchService(BranchRepository branches, BranchHoursRepository hours, BranchHolidayRepository holidays,
                  AuditRecorder audit) {
        this.branches = branches;
        this.hours = hours;
        this.holidays = holidays;
        this.audit = audit;
    }

    public record Day(int weekday, LocalTime opens, LocalTime closes) {
    }

    @PreAuthorize("hasAuthority('BRANCH_VIEW')")
    public List<Branch> list(CurrentUser user) {
        return branches.findAllByOrderByName().stream().filter(branch -> user.coversBranch(branch.getId())).toList();
    }

    @PreAuthorize("hasAuthority('BRANCH_VIEW')")
    public Branch get(CurrentUser user, UUID id) {
        // Another hospital's branch, a branch outside one's own and a made-up ID all look the same.
        return branches.findInTenant(id)
                .filter(branch -> user.coversBranch(branch.getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    @Transactional
    @PreAuthorize("hasAuthority('HOSPITAL_SETUP')")
    public Branch create(CurrentUser user, String name, String code, String timezone, String address) {
        checkTimezone(timezone);
        Branch branch = branches.saveAndFlush(new Branch(name, code, timezone, address));
        // Monday to Saturday, so that a new branch can take bookings before anyone edits its hours.
        for (int weekday = 1; weekday <= 6; weekday++) {
            hours.save(new BranchHours(branch.getId(), weekday, DEFAULT_OPENS, DEFAULT_CLOSES));
        }
        audit.record(user.userId(), "BRANCH_CREATED", "BRANCH", branch.getId());
        return branch;
    }

    @Transactional
    @PreAuthorize("hasAuthority('HOSPITAL_SETUP')")
    public Branch update(CurrentUser user, UUID id, String name, String timezone, String address, boolean active,
                         int version) {
        checkTimezone(timezone);
        Branch branch = get(user, id);
        if (branch.getVersion() != version) {
            throw new BusinessException(ErrorCode.STALE_VERSION);
        }
        branch.edit(name, timezone, address, active);
        audit.record(user.userId(), "BRANCH_CHANGED", "BRANCH", id);
        return branches.saveAndFlush(branch);
    }

    @PreAuthorize("hasAuthority('BRANCH_VIEW')")
    public List<BranchHours> hours(CurrentUser user, UUID id) {
        return hours.findByBranchIdOrderByWeekday(get(user, id).getId());
    }

    @Transactional
    @PreAuthorize("hasAuthority('HOSPITAL_SETUP')")
    public List<BranchHours> replaceHours(CurrentUser user, UUID id, List<Day> days) {
        get(user, id);
        Set<Integer> seen = new HashSet<>();
        for (Day day : days) {
            if (!seen.add(day.weekday()) || !day.closes().isAfter(day.opens())) {
                throw new BusinessException(ErrorCode.RULE_VIOLATED,
                        "Give each day once, with a closing time after its opening time.");
            }
        }
        hours.clear(id);
        days.forEach(day -> hours.save(new BranchHours(id, day.weekday(), day.opens(), day.closes())));
        hours.flush();
        audit.record(user.userId(), "BRANCH_HOURS_CHANGED", "BRANCH", id);
        return hours.findByBranchIdOrderByWeekday(id);
    }

    @PreAuthorize("hasAuthority('BRANCH_VIEW')")
    public List<BranchHoliday> holidays(CurrentUser user, UUID id) {
        get(user, id);
        return holidays.findByBranchIdAndHolidayDateGreaterThanEqualOrderByHolidayDate(id, LocalDate.now().minusDays(1));
    }

    @Transactional
    @PreAuthorize("hasAuthority('HOSPITAL_SETUP')")
    public BranchHoliday addHoliday(CurrentUser user, UUID id, LocalDate date, String name) {
        get(user, id);
        BranchHoliday holiday = holidays.saveAndFlush(new BranchHoliday(id, date, name));
        audit.record(user.userId(), "HOLIDAY_ADDED", "BRANCH", id);
        return holiday;
    }

    @Transactional
    @PreAuthorize("hasAuthority('HOSPITAL_SETUP')")
    public void removeHoliday(CurrentUser user, UUID id, UUID holidayId) {
        get(user, id);
        holidays.delete(holidays.findInBranch(holidayId, id)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND)));
        audit.record(user.userId(), "HOLIDAY_REMOVED", "BRANCH", id);
    }

    @Override
    public Map<UUID, String> names() {
        return branches.findAll().stream().collect(Collectors.toMap(Branch::getId, Branch::getName));
    }

    @Override
    public List<BranchInfo> all() {
        return branches.findAllByOrderByName().stream().map(BranchService::info).toList();
    }

    @Override
    public Optional<BranchInfo> find(UUID branchId) {
        return branches.findInTenant(branchId).map(BranchService::info);
    }

    @Override
    public Map<LocalDate, Opening> openings(UUID branchId, LocalDate from, LocalDate to) {
        Map<Integer, BranchHours> byWeekday = hours.findByBranchIdOrderByWeekday(branchId).stream()
                .collect(Collectors.toMap(BranchHours::getWeekday, Function.identity()));
        Set<LocalDate> closed = holidays.findByBranchIdAndHolidayDateGreaterThanEqualOrderByHolidayDate(branchId, from)
                .stream().map(BranchHoliday::getHolidayDate).collect(Collectors.toSet());
        return from.datesUntil(to.plusDays(1))
                .filter(date -> !closed.contains(date) && byWeekday.containsKey(date.getDayOfWeek().getValue()))
                .collect(Collectors.toMap(Function.identity(), date -> {
                    BranchHours day = byWeekday.get(date.getDayOfWeek().getValue());
                    return new Opening(day.getOpens(), day.getCloses());
                }));
    }

    private static BranchInfo info(Branch branch) {
        return new BranchInfo(branch.getId(), branch.getName(), branch.getCode(), ZoneId.of(branch.getTimezone()),
                branch.getAddress(), branch.isActive());
    }

    private static void checkTimezone(String timezone) {
        try {
            ZoneId.of(timezone);
        } catch (DateTimeException ex) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "This time zone does not exist.");
        }
    }
}
