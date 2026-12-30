package com.queueless.auth.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.queueless.audit.api.ActorNames;
import com.queueless.auth.api.Accounts;
import com.queueless.auth.domain.AppUser;
import com.queueless.auth.domain.PasswordResetToken;
import com.queueless.auth.domain.RoleAssignment;
import com.queueless.auth.domain.UserSession;
import com.queueless.auth.persistence.AppUserRepository;
import com.queueless.auth.persistence.PasswordResetTokenRepository;
import com.queueless.auth.persistence.RoleAssignmentRepository;
import com.queueless.auth.persistence.UserSessionRepository;
import com.queueless.organization.api.OrganizationActivated;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class AccountsService implements Accounts, ActorNames {

    static final Duration INVITATION_TTL = Duration.ofDays(7);

    private final AppUserRepository users;
    private final RoleAssignmentRepository assignments;
    private final PasswordResetTokenRepository resetTokens;
    private final UserSessionRepository sessions;
    private final PasswordEncoder passwords;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    AccountsService(AppUserRepository users, RoleAssignmentRepository assignments,
                    PasswordResetTokenRepository resetTokens, UserSessionRepository sessions,
                    PasswordEncoder passwords,
                    ApplicationEventPublisher events, Clock clock) {
        this.users = users;
        this.assignments = assignments;
        this.resetTokens = resetTokens;
        this.sessions = sessions;
        this.passwords = passwords;
        this.events = events;
        this.clock = clock;
    }

    record Invited(String email, String hospitalName, String rawToken) {

        @Override
        public String toString() {
            return "Invited[masked]";
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID findOrInvite(String email, String fullName, String phone, String hospitalName) {
        return users.findByNormalizedEmail(AppUser.normalizeEmail(email)).map(existing -> {
            if (!existing.isEmailVerified()) {
                handOver(existing.getId(), fullName, phone, hospitalName);
            }
            return existing.getId();
        }).orElseGet(() -> {
            // Nobody knows this password. The owner sets a real one through the emailed link.
            AppUser user = users.saveAndFlush(
                    new AppUser(email, fullName, phone, passwords.encode(OpaqueToken.generate())));
            sendInvitation(user, hospitalName);
            return user.getId();
        });
    }

    /**
     * Anyone can sign up with an address that is not theirs and wait for a hospital to give it a staff role. So whoever
     * opened the account loses it, and only the owner of the mailbox can set the next password.
     */
    private void handOver(UUID userId, String fullName, String phone, String hospitalName) {
        AppUser user = users.findForUpdate(userId).orElseThrow();
        user.changePassword(passwords.encode(OpaqueToken.generate()));
        user.updateProfile(fullName, phone);
        sessions.revokeAll(userId, UserSession.RevokedReason.PASSWORD_RESET, clock.instant());
        sendInvitation(user, hospitalName);
    }

    void sendInvitation(AppUser user, String hospitalName) {
        Instant now = clock.instant();
        resetTokens.retireAll(user.getId(), now);
        String rawToken = OpaqueToken.generate();
        resetTokens.save(new PasswordResetToken(user.getId(), OpaqueToken.hash(rawToken), now.plus(INVITATION_TTL)));
        events.publishEvent(new Invited(user.getEmail(), hospitalName, rawToken));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void grant(UUID userId, String role, UUID organizationId, UUID branchId) {
        if (!assignments.existsByUserIdAndRoleCodeAndOrganizationIdAndBranchId(userId, role, organizationId, branchId)) {
            assignments.saveAndFlush(new RoleAssignment(userId, role, organizationId, branchId, false));
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void revoke(UUID userId, String role, UUID organizationId) {
        assignments.remove(userId, role, organizationId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> holders(UUID organizationId, UUID branchId, Collection<String> roles) {
        return assignments.findByOrganizationIdAndRoleCodeInOrderByCreatedAt(organizationId, roles).stream()
                .filter(a -> a.getBranchId() == null || a.getBranchId().equals(branchId))
                .map(RoleAssignment::getUserId).distinct().toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Person> people(Collection<UUID> userIds) {
        return users.findAllById(userIds).stream().collect(Collectors.toMap(AppUser::getId,
                user -> new Person(user.getId(), user.getFullName(), user.getEmail(), user.getPhone(),
                        user.isEmailVerified())));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, String> namesOf(Collection<UUID> userIds) {
        return users.findAllById(userIds).stream().collect(Collectors.toMap(AppUser::getId, AppUser::getFullName));
    }

    /** The person who applied becomes the hospital's first administrator, in the same transaction. */
    @EventListener
    void addFirstAdministrator(OrganizationActivated hospital) {
        UUID userId = findOrInvite(hospital.contactEmail(), hospital.contactName(), hospital.contactPhone(),
                hospital.name());
        grant(userId, "HOSPITAL_ADMIN", hospital.organizationId(), null);
    }
}
