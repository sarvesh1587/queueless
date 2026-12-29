package com.queueless.queue.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.branch.api.BranchDirectory;
import com.queueless.doctor.api.DoctorDirectory;
import com.queueless.doctor.api.DoctorDirectory.DoctorInfo;
import com.queueless.queue.domain.ServiceCounter;
import com.queueless.queue.persistence.ServiceCounterRepository;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Rooms of a branch, who sits in them, and short announcements for its screens. */
@Service
@Transactional
public class RoomService {

    private static final String OPERATE = "hasAuthority('BRANCH_OPERATE')";

    private final ServiceCounterRepository counters;
    private final DoctorDirectory doctors;
    private final BranchDirectory branches;
    private final AuditRecorder audit;
    private final JdbcClient jdbc;
    private final Clock clock;

    RoomService(ServiceCounterRepository counters, DoctorDirectory doctors, BranchDirectory branches,
                AuditRecorder audit, JdbcClient jdbc, Clock clock) {
        this.counters = counters;
        this.doctors = doctors;
        this.branches = branches;
        this.audit = audit;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('QUEUE_VIEW')")
    public List<ServiceCounter> list(CurrentUser user) {
        return counters.findAllByOrderByName().stream().filter(c -> user.coversBranch(c.getBranchId())).toList();
    }

    @PreAuthorize(OPERATE)
    public ServiceCounter add(CurrentUser user, UUID branchId, String name, UUID doctorId) {
        requireBranch(user, branchId);
        sit(doctorId, branchId, null);
        ServiceCounter saved = counters.saveAndFlush(new ServiceCounter(branchId, name, doctorId));
        audit.record(user.userId(), "ROOM_ADDED", "ROOM", saved.getId());
        return saved;
    }

    @PreAuthorize(OPERATE)
    public ServiceCounter update(CurrentUser user, UUID id, String name, UUID doctorId, boolean active, int version) {
        ServiceCounter room = open(user, id);
        if (room.getVersion() != version) {
            throw new BusinessException(ErrorCode.STALE_VERSION);
        }
        sit(doctorId, room.getBranchId(), id);
        room.edit(name, active ? doctorId : null, active);
        audit.record(user.userId(), "ROOM_CHANGED", "ROOM", id);
        return counters.saveAndFlush(room);
    }

    /** A doctor takes a room for themselves, and leaves the one they had. */
    @PreAuthorize("hasAuthority('CONSULT')")
    public ServiceCounter take(CurrentUser user, UUID id) {
        ServiceCounter room = open(user, id);
        UUID self = doctors.ofUser(user.userId()).map(DoctorInfo::id).orElseThrow(QueueAccess::notFound);
        if (room.getCurrentDoctorId() != null && !room.getCurrentDoctorId().equals(self)) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "Another doctor is using this room.");
        }
        sit(self, room.getBranchId(), id);
        room.edit(room.getName(), self, room.isActive());
        return counters.saveAndFlush(room);
    }

    private void sit(UUID doctorId, UUID branchId, UUID roomId) {
        if (doctorId == null) {
            return;
        }
        doctors.find(doctorId).filter(DoctorInfo::active).filter(doctor -> doctor.branchId().equals(branchId))
                .orElseThrow(QueueAccess::notFound);
        for (ServiceCounter other : counters.findAllByOrderByName()) {
            if (doctorId.equals(other.getCurrentDoctorId()) && !other.getId().equals(roomId)) {
                other.edit(other.getName(), null, other.isActive());
                counters.saveAndFlush(other);
            }
        }
    }

    public record Announcement(UUID id, UUID branchId, String message, Instant endsAt) {
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('QUEUE_VIEW')")
    public List<Announcement> announcements(CurrentUser user, UUID branchId) {
        requireBranch(user, branchId);
        return current(branchId);
    }

    List<Announcement> current(UUID branchId) {
        return jdbc.sql("""
                SELECT id, branch_id, message, ends_at FROM announcement
                WHERE branch_id = ? AND ends_at > ? ORDER BY created_at DESC LIMIT 10
                """).params(branchId, clock.instant().atOffset(ZoneOffset.UTC)).query((rs, i) -> new Announcement(
                rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class), rs.getString("message"),
                rs.getTimestamp("ends_at").toInstant())).list();
    }

    @PreAuthorize(OPERATE)
    public void announce(CurrentUser user, UUID branchId, String message, int minutes) {
        requireBranch(user, branchId);
        jdbc.sql("INSERT INTO announcement (organization_id, branch_id, message, ends_at) VALUES (?, ?, ?, ?)")
                .params(user.organizationId(), branchId, message.strip(),
                        clock.instant().plus(Duration.ofMinutes(minutes)).atOffset(ZoneOffset.UTC)).update();
        audit.record(user.userId(), "ANNOUNCEMENT_ADDED", "BRANCH", branchId);
    }

    @PreAuthorize(OPERATE)
    public void removeAnnouncement(CurrentUser user, UUID id) {
        UUID branchId = jdbc.sql("SELECT branch_id FROM announcement WHERE id = ?").param(id).query(UUID.class)
                .optional().orElseThrow(QueueAccess::notFound);
        requireBranch(user, branchId);
        jdbc.sql("DELETE FROM announcement WHERE id = ?").param(id).update();
        audit.record(user.userId(), "ANNOUNCEMENT_REMOVED", "BRANCH", branchId);
    }

    private ServiceCounter open(CurrentUser user, UUID id) {
        return counters.findInTenant(id).filter(c -> user.coversBranch(c.getBranchId()))
                .orElseThrow(QueueAccess::notFound);
    }

    private void requireBranch(CurrentUser user, UUID branchId) {
        branches.find(branchId).filter(branch -> user.coversBranch(branch.id())).orElseThrow(QueueAccess::notFound);
    }
}
