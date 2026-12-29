# Foundation decisions

## Tenant isolation

A request passes four independent layers. Each has its own test in `TenantIsolationIT`.

1. **Session.** The active hospital is stored with the session on the server. No endpoint accepts an organization ID.
2. **Hibernate.** `@TenantId` adds the hospital to every entity query and insert.
3. **PostgreSQL.** Row-level security filters native SQL too. `TenantAwareTransactionManager` sets the hospital at the start of each transaction, and PostgreSQL drops it at the end, so a pooled connection cannot carry it over. With no hospital set, no tenant row is visible.
4. **Foreign keys.** `(organization_id, branch_id)` references both columns, so a row cannot point into another hospital.

PostgreSQL ignores row-level security for superusers and table owners. Migrations therefore run as the owner, the application connects as a second role that owns nothing, and `DatabaseRoleGuard` stops the application from starting if that is ever misconfigured.

`organization` and the sign-in tables are outside row-level security, because they are read before a hospital is known.

## Sessions

- The access token (10 minutes) names a user and a session, and nothing else. Roles and permissions are read on each request, so signing out, disabling an account, removing a role or suspending a hospital takes effect at once. This costs one or two indexed queries per request. A cache was planned and left out: under load these queries are a small part of an answer that takes about 10 ms, and a cache would let a removed role live on for a moment.
- The refresh token (7 days, at most 30 days per sign-in) works once. If a used token comes back after 10 seconds, two parties hold it, and the whole session ends. The 10 seconds let two tabs refresh together.
- Spring's resource-server support is not used, because it turns off CSRF checks for any request carrying a token. That is right for an `Authorization` header and wrong for a cookie.
- Passwords use BCrypt at strength 12. Five wrong passwords lock an account for 15 minutes. Redis counts attempts across instances, and PostgreSQL keeps its own count, so a Redis outage does not remove the lock.

## Differences from the approved plan

| Plan | Built | Reason |
| --- | --- | --- |
| Refresh tokens grouped by `family_id` | A `user_session` table | One row to lock and revoke, and a place for the active role |
| `role.id` | `role.code` is the key | A check constraint can require that only a super admin has no hospital |

## Known limits

- Email addresses are not verified at sign-up.
- Sign-up says when an email is already registered. Sign-in and password reset do not.
- A password reset email that fails to send is logged and not retried. It does not go through the outbox, because the link would then be stored in readable form. The person can ask for another one.
