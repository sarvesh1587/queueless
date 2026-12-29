package com.queueless.audit.application;

import java.util.UUID;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.shared.tenancy.TenantContext;
import com.queueless.shared.web.RequestIdFilter;
import org.slf4j.MDC;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
class JdbcAuditRecorder implements AuditRecorder {

    private final JdbcClient jdbc;

    JdbcAuditRecorder(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID actorId, String action, String entityType, UUID entityId) {
        jdbc.sql("""
                INSERT INTO audit_log (organization_id, actor_id, action, entity_type, entity_id, request_id)
                VALUES (:organization::uuid, :actor::uuid, :action, :type, :entity::uuid, :request)
                """)
                .param("organization", text(TenantContext.get()))
                .param("actor", text(actorId))
                .param("action", action)
                .param("type", entityType)
                .param("entity", text(entityId))
                .param("request", MDC.get(RequestIdFilter.MDC_KEY))
                .update();
    }

    private static String text(UUID id) {
        return id == null ? null : id.toString();
    }
}
