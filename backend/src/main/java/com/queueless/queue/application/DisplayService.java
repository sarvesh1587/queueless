package com.queueless.queue.application;

import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.branch.api.BranchDirectory;
import com.queueless.branch.api.BranchDirectory.BranchInfo;
import com.queueless.doctor.api.DoctorDirectory;
import com.queueless.doctor.api.DoctorDirectory.DoctorInfo;
import com.queueless.organization.api.OrganizationDirectory;
import com.queueless.queue.domain.Queue;
import com.queueless.queue.domain.QueueDay;
import com.queueless.queue.domain.QueueToken;
import com.queueless.queue.domain.ServiceCounter;
import com.queueless.queue.domain.TokenStatus;
import com.queueless.queue.persistence.QueueDayRepository;
import com.queueless.queue.persistence.QueueRepository;
import com.queueless.queue.persistence.QueueTokenRepository;
import com.queueless.queue.persistence.ServiceCounterRepository;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import com.queueless.shared.security.Sha256;
import com.queueless.shared.tenancy.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Waiting room screens. A screen has no login: it opens a link with a secret key, which can be switched off at any time.
 * It shows token codes and rooms, never a patient's name.
 */
@Service
public class DisplayService {

    private static final String OPERATE = "hasAuthority('BRANCH_OPERATE')";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int NEXT_SHOWN = 5;
    private static final int RECENT_SHOWN = 3;

    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;
    private final OrganizationDirectory organizations;
    private final BranchDirectory branches;
    private final DoctorDirectory doctors;
    private final QueueRepository queues;
    private final QueueDayRepository dayRows;
    private final QueueTokenRepository tokens;
    private final ServiceCounterRepository counters;
    private final QueueDays days;
    private final LineForecast forecasts;
    private final RoomService rooms;
    private final AuditRecorder audit;
    private final Clock clock;

    DisplayService(JdbcClient jdbc, PlatformTransactionManager transactions, OrganizationDirectory organizations,
                   BranchDirectory branches, DoctorDirectory doctors, QueueRepository queues, QueueDayRepository dayRows,
                   QueueTokenRepository tokens, ServiceCounterRepository counters, QueueDays days,
                   LineForecast forecasts, RoomService rooms, AuditRecorder audit, Clock clock) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactions);
        this.transaction.setReadOnly(true);
        this.organizations = organizations;
        this.branches = branches;
        this.doctors = doctors;
        this.queues = queues;
        this.dayRows = dayRows;
        this.tokens = tokens;
        this.counters = counters;
        this.days = days;
        this.forecasts = forecasts;
        this.rooms = rooms;
        this.audit = audit;
        this.clock = clock;
    }

    @Schema(requiredProperties = {"id", "branchId", "name", "queueIds", "active"})
    public record Screen(UUID id, UUID branchId, String name, List<UUID> queueIds, boolean active) {
    }

    @Transactional(readOnly = true)
    @PreAuthorize(OPERATE)
    public List<Screen> list(CurrentUser user) {
        return jdbc.sql("SELECT id, branch_id, name, queue_ids, active FROM display_screen ORDER BY name")
                .query((rs, i) -> new Screen(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                        rs.getString("name"), List.of((UUID[]) rs.getArray("queue_ids").getArray()),
                        rs.getBoolean("active")))
                .stream().filter(screen -> user.coversBranch(screen.branchId())).toList();
    }

    /** Returns the key once. Only its hash is kept. */
    @Transactional
    @PreAuthorize(OPERATE)
    public String add(CurrentUser user, UUID branchId, String name, List<UUID> queueIds) {
        branches.find(branchId).filter(branch -> user.coversBranch(branch.id())).orElseThrow(QueueAccess::notFound);
        for (UUID queueId : queueIds) {
            queues.findInTenant(queueId).filter(queue -> queue.getBranchId().equals(branchId))
                    .orElseThrow(QueueAccess::notFound);
        }
        byte[] secret = new byte[24];
        RANDOM.nextBytes(secret);
        String key = encode(user.organizationId()) + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        UUID id = jdbc.sql("""
                INSERT INTO display_screen (organization_id, branch_id, name, key_hash, queue_ids)
                VALUES (?, ?, ?, ?, ?) RETURNING id
                """).params(user.organizationId(), branchId, name.strip(), Sha256.hex(key),
                queueIds.toArray(UUID[]::new)).query(UUID.class).single();
        audit.record(user.userId(), "DISPLAY_ADDED", "DISPLAY", id);
        return key;
    }

    @Transactional
    @PreAuthorize(OPERATE)
    public void switchOff(CurrentUser user, UUID id) {
        UUID branchId = jdbc.sql("SELECT branch_id FROM display_screen WHERE id = ?").param(id).query(UUID.class)
                .optional().filter(user::coversBranch).orElseThrow(QueueAccess::notFound);
        jdbc.sql("UPDATE display_screen SET active = false WHERE id = ? AND branch_id = ?").params(id, branchId).update();
        audit.record(user.userId(), "DISPLAY_REMOVED", "DISPLAY", id);
    }

    @Schema(requiredProperties = {"code", "status"})
    public record NowServing(String code, TokenStatus status, String room, Instant calledAt) {
    }

    @Schema(requiredProperties = {"queueId", "name", "status", "now", "next", "recent", "waiting"})
    public record Lane(UUID queueId, String name, String doctorName, QueueDay.Status status, String pausedReason,
                       List<NowServing> now, List<String> next,
                       @Schema(description = "Called before those, latest first") List<String> recent, int waiting) {
    }

    @Schema(requiredProperties = {"displayId", "branchId", "hospitalName", "branchName", "timezone", "lanes",
        "announcements", "at"})
    public record Board(UUID displayId, UUID branchId, String hospitalName, String branchName, String timezone,
                        List<Lane> lanes, List<String> announcements, Instant at) {
    }

    /** The key names its hospital, because without an active hospital no table shows any row. */
    public Board show(String key) {
        UUID organizationId = organizationOf(key);
        String hospital = organizations.activeNames(List.of(organizationId)).get(organizationId);
        if (hospital == null) {
            throw QueueAccess.notFound();
        }
        return TenantContext.callAs(organizationId, () -> transaction.execute(status -> {
            Screen screen = jdbc.sql("""
                    SELECT id, branch_id, name, queue_ids, active FROM display_screen WHERE key_hash = ? AND active
                    """).param(Sha256.hex(key)).query((rs, i) -> new Screen(rs.getObject("id", UUID.class),
                    rs.getObject("branch_id", UUID.class), rs.getString("name"),
                    List.of((UUID[]) rs.getArray("queue_ids").getArray()), true)).optional()
                    .orElseThrow(QueueAccess::notFound);
            BranchInfo branch = branches.find(screen.branchId()).orElseThrow();
            Map<UUID, DoctorInfo> doctorsById = QueueBoard.byId(doctors.all(), DoctorInfo::id);
            Map<UUID, ServiceCounter> roomsById = QueueBoard.byId(counters.findAllByOrderByName(), ServiceCounter::getId);
            List<Lane> lanes = queues.findAllByOrderByName().stream().filter(Queue::isActive)
                    .filter(q -> q.getBranchId().equals(branch.id()))
                    .filter(q -> screen.queueIds().isEmpty() || screen.queueIds().contains(q.getId()))
                    .map(q -> lane(q, doctorsById, roomsById)).toList();
            return new Board(screen.id(), branch.id(), hospital, branch.name(), branch.zone().getId(), lanes,
                    rooms.current(branch.id()).stream().map(RoomService.Announcement::message).toList(),
                    clock.instant());
        }));
    }

    private Lane lane(Queue queue, Map<UUID, DoctorInfo> doctorsById, Map<UUID, ServiceCounter> roomsById) {
        String doctor = queue.getDoctorId() == null ? null : doctorsById.get(queue.getDoctorId()).name();
        QueueDay day = dayRows.findByQueueIdAndServiceDate(queue.getId(), days.today(queue)).orElse(null);
        if (day == null) {
            return new Lane(queue.getId(), queue.getName(), doctor, QueueDay.Status.OPEN, null, List.of(), List.of(),
                    List.of(), 0);
        }
        List<QueueToken> active = tokens.findByQueueDayIdAndStatusIn(day.getId(),
                List.of(TokenStatus.WAITING, TokenStatus.CALLED, TokenStatus.IN_SERVICE));
        Map<UUID, QueueToken> byId = QueueBoard.byId(active, QueueToken::getId);
        List<UUID> line = forecasts.of(queue, day, active).line();
        List<NowServing> now = active.stream().filter(t -> t.getStatus() != TokenStatus.WAITING)
                .sorted(Comparator.comparing(QueueToken::getCalledAt).reversed())
                .map(t -> new NowServing(t.getCode(), t.getStatus(),
                        t.getCounterId() == null ? null : roomsById.get(t.getCounterId()).getName(), t.getCalledAt()))
                .toList();
        return new Lane(queue.getId(), queue.getName(), doctor, day.getStatus(), day.getPausedReason(), now,
                line.stream().limit(NEXT_SHOWN).map(id -> byId.get(id).getCode()).toList(), recent(day.getId()),
                line.size());
    }

    private List<String> recent(UUID dayId) {
        return jdbc.sql("""
                SELECT code FROM queue_token WHERE queue_day_id = ? AND status IN ('COMPLETED', 'SKIPPED')
                ORDER BY called_at DESC LIMIT ?
                """).params(dayId, RECENT_SHOWN).query(String.class).list();
    }

    private static String encode(UUID id) {
        ByteBuffer bytes = ByteBuffer.allocate(16).putLong(id.getMostSignificantBits())
                .putLong(id.getLeastSignificantBits());
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.array());
    }

    private static UUID organizationOf(String key) {
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(Arrays.stream(key.split("\\.")).findFirst().orElse(""));
            if (bytes.length == 16) {
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                return new UUID(buffer.getLong(), buffer.getLong());
            }
        } catch (IllegalArgumentException ex) {
            // Falls through: a damaged link looks the same as one that never existed.
        }
        throw new BusinessException(ErrorCode.NOT_FOUND);
    }
}
