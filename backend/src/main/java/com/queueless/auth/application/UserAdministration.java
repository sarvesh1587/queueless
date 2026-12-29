package com.queueless.auth.application;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.auth.domain.AppUser;
import com.queueless.auth.domain.UserSession;
import com.queueless.auth.persistence.AppUserRepository;
import com.queueless.auth.persistence.UserSessionRepository;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Closing and reopening accounts, for the platform team. Looked up by exact email, so nobody can browse people. */
@Service
@PreAuthorize("hasAuthority('PLATFORM_MANAGE')")
public class UserAdministration {

    private final AppUserRepository users;
    private final UserSessionRepository sessions;
    private final AuditRecorder audit;
    private final Clock clock;

    UserAdministration(AppUserRepository users, UserSessionRepository sessions, AuditRecorder audit, Clock clock) {
        this.users = users;
        this.sessions = sessions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<AppUser> find(String email) {
        return users.findByNormalizedEmail(AppUser.normalizeEmail(email)).stream().toList();
    }

    @Transactional
    public AppUser changeStatus(CurrentUser admin, UUID userId, AppUser.Status status) {
        if (admin.userId().equals(userId)) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "You cannot disable your own account.");
        }
        AppUser user = users.findForUpdate(userId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        user.changeStatus(status);
        if (status == AppUser.Status.DISABLED) {
            sessions.revokeAll(userId, UserSession.RevokedReason.ACCOUNT_DISABLED, clock.instant());
        }
        audit.record(admin.userId(), "ACCOUNT_" + status, "USER", userId);
        return user;
    }
}
