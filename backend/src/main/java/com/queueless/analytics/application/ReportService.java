package com.queueless.analytics.application;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reports for hospital administrators and branch managers.
 *
 * <p>This is the only module that reads other modules' tables, and it never writes to them. A report joins and groups
 * many rows, which would be slow and awkward through the modules' interfaces. Row-level security still applies.
 */
@Service
@Transactional(readOnly = true)
@PreAuthorize("hasAuthority('ANALYTICS_VIEW')")
public class ReportService {

    private static final int LONGEST_RANGE = 366;
    /** Tokens of the chosen days and branch, with the waiting time in minutes. */
    private static final String TOKENS = """
            WITH t AS (
                SELECT k.*, q.branch_id, q.department_id, b.timezone,
                       extract(epoch FROM k.first_called_at - k.queued_at) / 60 AS wait
                FROM queue_token k
                JOIN queue_day d ON d.id = k.queue_day_id
                JOIN queue q ON q.id = d.queue_id
                JOIN branch b ON b.id = q.branch_id
                WHERE k.service_date BETWEEN :from AND :to AND (:branch::uuid IS NULL OR q.branch_id = :branch::uuid)
            )
            """;
    private static final String SERVED = "status = 'COMPLETED'";
    private static final String MEASURED = "status = 'COMPLETED' AND NOT auto_closed";

    private final JdbcClient jdbc;

    ReportService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Schema(requiredProperties = {"issued", "served", "missed", "cancelled", "booked", "bookedMissed", "ratings"})
    public record Summary(int issued, int served, int missed, int cancelled, Double averageWait, Double longWait,
                          Double averageVisit, int booked, int bookedMissed, Double rating, int ratings,
                          Double estimateError) {
    }

    @Schema(requiredProperties = {"date", "issued", "served", "missed"})
    public record Day(LocalDate date, int issued, int served, int missed, Double averageWait) {
    }

    @Schema(requiredProperties = {"hour", "arrivals"})
    public record Hour(int hour, int arrivals, Double averageWait) {
    }

    @Schema(requiredProperties = {"id", "name", "served", "missed"})
    public record Group(UUID id, String name, int served, int missed, Double averageWait, Double averageVisit,
                        Double rating) {
    }

    @Schema(requiredProperties = {"from", "to", "summary", "days", "hours", "departments", "doctors"})
    public record Report(LocalDate from, LocalDate to, Summary summary, List<Day> days, List<Hour> hours,
                         List<Group> departments, List<Group> doctors) {
    }

    /** All waiting and visit times are in minutes. {@code longWait} is the time nine out of ten people waited less than. */
    public Report report(CurrentUser user, UUID branchId, LocalDate from, LocalDate to) {
        if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= LONGEST_RANGE) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "Choose a period of at most one year.");
        }
        UUID branch = user.branchId() != null ? user.branchId() : branchId;
        if (branchId != null && !user.coversBranch(branchId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return new Report(from, to, summary(branch, from, to), days(branch, from, to), hours(branch, from, to),
                groups(branch, from, to, "JOIN department g ON g.id = t.department_id", "g.name"),
                groups(branch, from, to, "JOIN doctor g ON g.id = t.serving_doctor_id", "g.display_name"));
    }

    private JdbcClient.StatementSpec query(String sql, UUID branch, LocalDate from, LocalDate to) {
        return jdbc.sql(TOKENS + sql).param("from", from).param("to", to)
                .param("branch", branch == null ? null : branch.toString());
    }

    private Summary summary(UUID branch, LocalDate from, LocalDate to) {
        return query("""
                SELECT count(*) AS issued,
                       count(*) FILTER (WHERE %s) AS served,
                       count(*) FILTER (WHERE status = 'NO_SHOW') AS missed,
                       count(*) FILTER (WHERE status = 'CANCELLED') AS cancelled,
                       round(avg(wait), 1) AS average_wait,
                       round((percentile_cont(0.9) WITHIN GROUP (ORDER BY wait))::numeric, 1) AS long_wait,
                       round(avg(service_seconds) FILTER (WHERE %s) / 60, 1) AS average_visit,
                       (SELECT count(*) FROM appointment a JOIN branch b ON b.id = a.branch_id
                        WHERE (a.starts_at AT TIME ZONE b.timezone)::date BETWEEN :from AND :to
                          AND (:branch::uuid IS NULL OR a.branch_id = :branch::uuid)
                          AND a.status NOT IN ('OFFERED', 'RESCHEDULED')) AS booked,
                       (SELECT count(*) FROM appointment a JOIN branch b ON b.id = a.branch_id
                        WHERE (a.starts_at AT TIME ZONE b.timezone)::date BETWEEN :from AND :to
                          AND (:branch::uuid IS NULL OR a.branch_id = :branch::uuid)
                          AND a.status = 'NO_SHOW') AS booked_missed,
                       (SELECT round(avg(f.rating), 1) FROM feedback f JOIN t ON t.id = f.token_id) AS rating,
                       (SELECT count(*) FROM feedback f JOIN t ON t.id = f.token_id) AS ratings,
                       round((percentile_cont(0.5) WITHIN GROUP (
                           ORDER BY abs(extract(epoch FROM first_called_at - first_eta_at)) / 60))::numeric, 1)
                           AS estimate_error
                FROM t
                """.formatted(SERVED, MEASURED), branch, from, to).query((rs, i) -> new Summary(rs.getInt("issued"),
                rs.getInt("served"), rs.getInt("missed"), rs.getInt("cancelled"), decimal(rs, "average_wait"),
                decimal(rs, "long_wait"), decimal(rs, "average_visit"), rs.getInt("booked"), rs.getInt("booked_missed"),
                decimal(rs, "rating"), rs.getInt("ratings"), decimal(rs, "estimate_error"))).single();
    }

    /** Days without anybody are listed too, so a chart does not hide them. */
    private List<Day> days(UUID branch, LocalDate from, LocalDate to) {
        return query("""
                SELECT day::date AS day, count(t.id) AS issued, count(*) FILTER (WHERE t.status = 'COMPLETED') AS served,
                       count(*) FILTER (WHERE t.status = 'NO_SHOW') AS missed, round(avg(t.wait), 1) AS average_wait
                FROM generate_series(:from::date, :to::date, interval '1 day') day
                LEFT JOIN t ON t.service_date = day::date
                GROUP BY day ORDER BY day
                """, branch, from, to).query((rs, i) -> new Day(rs.getObject("day", LocalDate.class),
                rs.getInt("issued"), rs.getInt("served"), rs.getInt("missed"), decimal(rs, "average_wait"))).list();
    }

    private List<Hour> hours(UUID branch, LocalDate from, LocalDate to) {
        return query("""
                SELECT extract(hour FROM queued_at AT TIME ZONE timezone)::int AS hour, count(*) AS arrivals,
                       round(avg(wait), 1) AS average_wait
                FROM t GROUP BY 1 ORDER BY 1
                """, branch, from, to).query((rs, i) -> new Hour(rs.getInt("hour"), rs.getInt("arrivals"),
                decimal(rs, "average_wait"))).list();
    }

    /** {@code join} and {@code name} are constants of this class, never input. */
    private List<Group> groups(UUID branch, LocalDate from, LocalDate to, String join, String name) {
        return query("""
                SELECT g.id, %s AS name, count(*) FILTER (WHERE t.status = 'COMPLETED') AS served,
                       count(*) FILTER (WHERE t.status = 'NO_SHOW') AS missed, round(avg(t.wait), 1) AS average_wait,
                       round(avg(t.service_seconds) FILTER (WHERE t.status = 'COMPLETED' AND NOT t.auto_closed) / 60, 1)
                           AS average_visit,
                       round(avg(f.rating), 1) AS rating
                FROM t %s LEFT JOIN feedback f ON f.token_id = t.id
                GROUP BY g.id, %s ORDER BY served DESC, name
                """.formatted(name, join, name), branch, from, to).query((rs, i) -> new Group(
                rs.getObject("id", UUID.class), rs.getString("name"), rs.getInt("served"), rs.getInt("missed"),
                decimal(rs, "average_wait"), decimal(rs, "average_visit"), decimal(rs, "rating"))).list();
    }

    static Double decimal(ResultSet rs, String column) throws SQLException {
        BigDecimal value = rs.getBigDecimal(column);
        return value == null ? null : value.doubleValue();
    }
}
