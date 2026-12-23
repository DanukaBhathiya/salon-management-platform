package io.github.danukabhathiya.salon.tenant;

import io.github.danukabhathiya.salon.common.ApiException;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Who the current thread acts for. {@link TenantAwareTransactionManager} copies it into each database
 * transaction, where Row-Level Security reads it. Background jobs must set it explicitly with {@link #call}.
 */
public final class TenantContext {

    record Scope(UUID userId, UUID tenantId) {}

    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();

    private TenantContext() {}

    static Scope current() {
        return CURRENT.get();
    }

    static void set(UUID userId, UUID tenantId) {
        CURRENT.set(new Scope(userId, tenantId));
    }

    static void clear() {
        CURRENT.remove();
    }

    public static UUID requireTenantId() {
        var scope = CURRENT.get();
        if (scope == null || scope.tenantId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "TENANT_REQUIRED", "Choose a salon first.");
        }
        return scope.tenantId();
    }

    /** Runs work for the given identity. The caller must already have authorized it. */
    public static <T> T call(UUID userId, UUID tenantId, Supplier<T> work) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("The tenant cannot change inside a transaction");
        }
        var previous = CURRENT.get();
        set(userId, tenantId);
        try {
            return work.get();
        } finally {
            if (previous == null) {
                clear();
            } else {
                CURRENT.set(previous);
            }
        }
    }
}
