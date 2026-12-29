package com.queueless.organization.application;

import java.text.Normalizer;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.organization.api.OrganizationActivated;
import com.queueless.organization.domain.Organization;
import com.queueless.organization.domain.Organization.Status;
import com.queueless.organization.persistence.OrganizationRepository;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import com.queueless.shared.security.RateLimiter;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Hospitals ask to join; the platform team decides. */
@Service
public class OrganizationService {

    private final OrganizationRepository organizations;
    private final PlatformSettingsService settings;
    private final RateLimiter limiter;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;

    OrganizationService(OrganizationRepository organizations, PlatformSettingsService settings, RateLimiter limiter,
                        AuditRecorder audit, ApplicationEventPublisher events) {
        this.organizations = organizations;
        this.settings = settings;
        this.limiter = limiter;
        this.audit = audit;
        this.events = events;
    }

    @Transactional
    public void apply(String name, String contactName, String email, String phone, String ip) {
        limiter.acquire("apply:ip:" + ip, 5, Duration.ofHours(1));
        if (!settings.current().applicationsOpen()) {
            throw new BusinessException(ErrorCode.APPLICATIONS_CLOSED);
        }
        Organization saved = organizations.saveAndFlush(
                Organization.application(name, freeSlug(name), contactName, email, phone));
        audit.record(null, "HOSPITAL_APPLIED", "ORGANIZATION", saved.getId());
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PLATFORM_MANAGE')")
    public Page<Organization> list(Status status, Pageable page) {
        return organizations.findByStatusIn(status == null ? List.of(Status.values()) : List.of(status), page);
    }

    @Transactional
    @PreAuthorize("hasAuthority('PLATFORM_MANAGE')")
    public Organization changeStatus(CurrentUser user, UUID id, Status next, int version) {
        Organization organization = organizations.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (organization.getVersion() != version) {
            throw new BusinessException(ErrorCode.STALE_VERSION);
        }
        boolean firstActivation = organization.getStatus() == Status.PENDING && next == Status.ACTIVE;
        organization.changeStatus(next);
        organizations.saveAndFlush(organization);
        audit.record(user.userId(), "HOSPITAL_" + next, "ORGANIZATION", id);
        if (firstActivation && organization.getContactEmail() != null) {
            events.publishEvent(new OrganizationActivated(id, organization.getName(), organization.getContactName(),
                    organization.getContactEmail(), organization.getContactPhone()));
        }
        return organization;
    }

    private String freeSlug(String name) {
        String base = Normalizer.normalize(name, Normalizer.Form.NFD).toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        if (base.isEmpty()) {
            base = "hospital";
        }
        return organizations.existsBySlug(base) ? base + "-" + UUID.randomUUID().toString().substring(0, 6) : base;
    }
}
