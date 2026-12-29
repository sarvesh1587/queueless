package com.queueless.auth.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.queueless.organization.api.OrganizationDirectory;
import com.queueless.shared.security.CurrentUser;
import com.queueless.shared.security.SessionDirectory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Runs on every signed-in request, so it is one primary-key query, plus one for the organization's status. */
@Repository
class JdbcSessionDirectory implements SessionDirectory {

    private final JdbcClient jdbc;
    private final OrganizationDirectory organizations;
    private final Clock clock;

    JdbcSessionDirectory(JdbcClient jdbc, OrganizationDirectory organizations, Clock clock) {
        this.jdbc = jdbc;
        this.organizations = organizations;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CurrentUser> findLive(UUID sessionId, UUID userId) {
        return jdbc.sql("""
                SELECT s.id AS session_id, s.user_id, ra.id AS assignment_id, ra.role_code,
                       ra.organization_id, ra.branch_id,
                       ARRAY(SELECT rp.permission_code FROM role_permission rp
                             WHERE rp.role_code = ra.role_code
                             UNION SELECT 'URGENCY_SET' WHERE ra.can_set_urgency) AS permissions
                FROM user_session s
                JOIN app_user u ON u.id = s.user_id
                LEFT JOIN role_assignment ra ON ra.id = s.role_assignment_id AND ra.user_id = s.user_id
                WHERE s.id = :session AND s.user_id = :user
                  AND s.revoked_at IS NULL AND s.expires_at > :now AND u.status = 'ACTIVE'
                """)
                .param("session", sessionId)
                .param("user", userId)
                .param("now", clock.instant().atOffset(ZoneOffset.UTC))
                .query(JdbcSessionDirectory::map)
                .optional()
                .map(this::withoutInactiveOrganization);
    }

    /** Suspending a hospital ends everyone's work there at once, but not their sign-in. */
    private CurrentUser withoutInactiveOrganization(CurrentUser user) {
        UUID organizationId = user.organizationId();
        if (organizationId == null || organizations.activeNames(Set.of(organizationId)).containsKey(organizationId)) {
            return user;
        }
        return new CurrentUser(user.userId(), user.sessionId(), null, null, null, null, Set.of());
    }

    private static CurrentUser map(ResultSet row, int index) throws SQLException {
        return new CurrentUser(
                row.getObject("user_id", UUID.class),
                row.getObject("session_id", UUID.class),
                row.getObject("assignment_id", UUID.class),
                row.getString("role_code"),
                row.getObject("organization_id", UUID.class),
                row.getObject("branch_id", UUID.class),
                Set.of((String[]) row.getArray("permissions").getArray()));
    }
}
