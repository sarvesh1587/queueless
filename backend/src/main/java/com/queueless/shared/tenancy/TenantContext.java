package com.queueless.shared.tenancy;

import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.transaction.support.TransactionSynchronizationManager;

/** The hospital the current thread works for. Empty means no tenant data is visible at all. */
public final class TenantContext {

    private static final ThreadLocal<UUID> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    /** The current organization, or null when none is active. */
    public static UUID get() {
        return CURRENT.get();
    }

    /**
     * Runs work for one organization and restores the previous one afterwards.
     * The tenant is fixed when a transaction starts, so switching inside one is a programming error.
     */
    public static <T> T callAs(UUID organizationId, Supplier<T> work) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("The tenant cannot change inside a transaction");
        }
        UUID previous = CURRENT.get();
        set(organizationId);
        try {
            return work.get();
        } finally {
            set(previous);
        }
    }

    /** For the request filter only, which must call this again with null when the request ends. */
    public static void set(UUID organizationId) {
        if (organizationId == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(organizationId);
        }
    }
}
