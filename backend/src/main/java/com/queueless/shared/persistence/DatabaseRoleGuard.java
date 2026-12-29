package com.queueless.shared.persistence;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Row-level security silently does nothing for a superuser, a BYPASSRLS role or the owner of a table.
 * Connecting as one of those by mistake would remove a whole isolation layer, so the application refuses to start.
 */
@Component
class DatabaseRoleGuard implements InitializingBean {

    private final JdbcClient jdbc;

    DatabaseRoleGuard(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void afterPropertiesSet() {
        boolean bypassesIsolation = jdbc.sql("""
                SELECT r.rolsuper OR r.rolbypassrls OR EXISTS (
                           SELECT 1 FROM pg_class c
                           WHERE c.relnamespace = 'public'::regnamespace AND c.relkind = 'r'
                             AND pg_has_role(current_user, c.relowner, 'USAGE'))
                FROM pg_roles r WHERE r.rolname = current_user
                """).query(Boolean.class).single();
        if (bypassesIsolation) {
            throw new IllegalStateException(
                    "DB_APP_USER can bypass row-level security. Use a role that is not a superuser and owns no tables.");
        }
    }
}
