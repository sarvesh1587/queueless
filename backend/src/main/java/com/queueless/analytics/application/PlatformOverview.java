package com.queueless.analytics.application;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.queueless.organization.api.OrganizationDirectory;
import com.queueless.shared.tenancy.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Usage of each hospital for the platform administrator: totals only, and never anything about a patient. */
@Service
@PreAuthorize("hasAuthority('PLATFORM_MANAGE')")
public class PlatformOverview {

    private final OrganizationDirectory organizations;
    private final TransactionTemplate transaction;
    private final JdbcClient jdbc;
    private final Clock clock;

    PlatformOverview(OrganizationDirectory organizations, TransactionTemplate transaction, JdbcClient jdbc, Clock clock) {
        this.organizations = organizations;
        this.transaction = transaction;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Schema(requiredProperties = {"organizationId", "name", "branches", "doctors", "patients", "tokens", "appointments"})
    public record Usage(UUID organizationId, String name, int branches, int doctors, int patients,
                        @Schema(description = "Last 30 days") int tokens,
                        @Schema(description = "Last 30 days") int appointments) {
    }

    /** The administrator belongs to no hospital, so each one is counted as its own tenant. */
    public List<Usage> usage() {
        LocalDate since = LocalDate.now(clock).minusDays(30);
        return organizations.active().stream().map(hospital -> TenantContext.callAs(hospital.id(),
                () -> transaction.execute(status -> jdbc.sql("""
                        SELECT (SELECT count(*) FROM branch WHERE active) AS branches,
                               (SELECT count(*) FROM doctor WHERE active) AS doctors,
                               (SELECT count(*) FROM patient) AS patients,
                               (SELECT count(*) FROM queue_token WHERE service_date >= :since) AS tokens,
                               (SELECT count(*) FROM appointment WHERE starts_at >= :since AND status <> 'OFFERED')
                                   AS appointments
                        """).param("since", since).query((rs, i) -> new Usage(hospital.id(), hospital.name(),
                        rs.getInt("branches"), rs.getInt("doctors"), rs.getInt("patients"), rs.getInt("tokens"),
                        rs.getInt("appointments"))).single()))).toList();
    }
}
