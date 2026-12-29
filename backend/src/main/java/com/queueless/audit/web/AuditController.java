package com.queueless.audit.web;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.queueless.audit.api.ActorNames;
import com.queueless.shared.web.PageResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/audit-logs")
class AuditController {

    private final JdbcClient jdbc;
    private final ActorNames actors;

    AuditController(JdbcClient jdbc, ActorNames actors) {
        this.jdbc = jdbc;
        this.actors = actors;
    }

    @Schema(requiredProperties = {"id", "action", "entityType", "occurredAt"})
    record AuditEntry(UUID id, String action, String entityType, UUID entityId, String actorName, Instant occurredAt) {
    }

    private record Row(UUID id, UUID actorId, String action, String entityType, UUID entityId, OffsetDateTime at) {
    }

    /** Row-level security limits this to the active hospital. */
    @GetMapping
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('AUDIT_VIEW')")
    public PageResponse<AuditEntry> list(@RequestParam(required = false) Instant from,
                                         @RequestParam(required = false) Instant to,
                                         @RequestParam(required = false) String action,
                                         @RequestParam(defaultValue = "0") @Min(0) int page,
                                         @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        String where = " WHERE occurred_at >= :from AND occurred_at < :to AND (:action::text IS NULL OR action = :action)";
        Map<String, Object> filter = new HashMap<>();
        filter.put("from", at(from, Instant.EPOCH));
        filter.put("to", at(to, Instant.parse("9999-01-01T00:00:00Z")));
        filter.put("action", action);
        List<Row> rows = jdbc.sql("SELECT id, actor_id, action, entity_type, entity_id, occurred_at AS at FROM audit_log"
                        + where + " ORDER BY occurred_at DESC, id DESC LIMIT " + size + " OFFSET " + (long) page * size)
                .params(filter).query(Row.class).list();
        long total = jdbc.sql("SELECT count(*) FROM audit_log" + where).params(filter).query(Long.class).single();
        Map<UUID, String> names = actors.namesOf(
                rows.stream().map(Row::actorId).filter(Objects::nonNull).distinct().toList());
        return new PageResponse<>(rows.stream().map(r -> new AuditEntry(r.id(), r.action(), r.entityType(),
                r.entityId(), r.actorId() == null ? null : names.get(r.actorId()), r.at().toInstant())).toList(),
                page, size, total);
    }

    private static OffsetDateTime at(Instant value, Instant fallback) {
        return (value == null ? fallback : value).atOffset(ZoneOffset.UTC);
    }
}
