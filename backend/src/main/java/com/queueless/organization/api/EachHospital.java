package com.queueless.organization.api;

import java.util.UUID;
import java.util.function.Consumer;

import com.queueless.shared.tenancy.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Runs background work for one active hospital after the other, each as its own tenant. A failure in one hospital
 * does not stop the rest. Several instances may run the same job, so the work itself must be safe to repeat.
 */
@Component
public class EachHospital {

    private static final Logger log = LoggerFactory.getLogger(EachHospital.class);

    private final OrganizationDirectory organizations;

    EachHospital(OrganizationDirectory organizations) {
        this.organizations = organizations;
    }

    public void run(String job, Consumer<UUID> work) {
        for (UUID id : organizations.activeIds()) {
            try {
                TenantContext.callAs(id, () -> {
                    work.accept(id);
                    return null;
                });
            } catch (RuntimeException ex) {
                log.warn("Job {} failed for hospital {}: {}", job, id, ex.toString());
            }
        }
    }
}
