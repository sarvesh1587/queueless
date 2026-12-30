package com.queueless.auth.application;

import java.time.Clock;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.auth.domain.AppUser;
import com.queueless.auth.domain.RoleAssignment;
import com.queueless.auth.persistence.AppUserRepository;
import com.queueless.auth.persistence.RoleAssignmentRepository;
import com.queueless.auth.domain.PasswordPolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Creates the first super admin from the environment, once. It never changes an existing one. */
@Component
class BootstrapAdmin implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapAdmin.class);
    private static final long LOCK_ID = 7_305_001L;

    private final BootstrapAdminProperties properties;
    private final AppUserRepository users;
    private final RoleAssignmentRepository assignments;
    private final PasswordEncoder passwords;
    private final AuditRecorder audit;
    private final JdbcClient jdbc;
    private final Clock clock;

    BootstrapAdmin(BootstrapAdminProperties properties, AppUserRepository users, RoleAssignmentRepository assignments,
                   PasswordEncoder passwords, AuditRecorder audit, JdbcClient jdbc, Clock clock) {
        this.properties = properties;
        this.users = users;
        this.assignments = assignments;
        this.passwords = passwords;
        this.audit = audit;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        // Two instances may start together on an empty database.
        jdbc.sql("SELECT pg_advisory_xact_lock(:id)").param("id", LOCK_ID).query((row, index) -> 0).single();
        if (assignments.existsByRoleCode(RoleAssignment.SUPER_ADMIN)) {
            return;
        }
        if (!properties.isSet()) {
            log.warn("There is no super admin. Set BOOTSTRAP_ADMIN_EMAIL and BOOTSTRAP_ADMIN_PASSWORD to create one.");
            return;
        }
        if (!PasswordPolicy.accepts(properties.password())) {
            throw new IllegalStateException("BOOTSTRAP_ADMIN_PASSWORD: " + PasswordPolicy.DESCRIPTION);
        }
        if (users.findByNormalizedEmail(AppUser.normalizeEmail(properties.email())).isPresent()) {
            throw new IllegalStateException("BOOTSTRAP_ADMIN_EMAIL already belongs to an ordinary account");
        }
        AppUser admin = new AppUser(
                properties.email(), "Platform administrator", null, passwords.encode(properties.password()));
        // Whoever sets up the server vouches for the address.
        admin.confirmEmail(clock.instant());
        users.saveAndFlush(admin);
        assignments.saveAndFlush(RoleAssignment.superAdmin(admin.getId()));
        audit.record(admin.getId(), "SUPER_ADMIN_CREATED", "USER", admin.getId());
        log.info("Created the first super admin");
    }
}
