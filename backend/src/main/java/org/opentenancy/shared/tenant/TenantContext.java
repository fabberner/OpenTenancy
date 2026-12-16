package org.opentenancy.shared.tenant;

import java.util.HashMap;
import java.util.Map;
import java.util.OptionalLong;

import org.opentenancy.shared.logging.LogContext;

/**
 * Tenant (organization) and acting user of the current unit of work, bound as a {@link ScopedValue}.
 *
 * <p>HTTP requests are bound by {@code TenantContextFilter} after authentication. Background jobs
 * and other code without a request must bind the tenant explicitly with {@link #callWithTenant}.
 * Every database connection handed out by {@link TenantAwareDataSource} carries both values:
 * PostgreSQL row-level security filters by the tenant (ADR-002), and the audit triggers record the
 * user as {@code created_by} / {@code updated_by} (ADR-013). Portal logins (ADR-019) are no users; their portal account
 * is recorded as actor in the audit log instead.
 */
public final class TenantContext {

    private record Binding(long tenantId, Long userId, Long portalAccountId) {
    }

    private static final ScopedValue<Binding> BINDING = ScopedValue.newInstance();

    private TenantContext() {
    }

    /** The bound tenant, or empty if the code runs without tenant (then RLS returns no rows). */
    public static OptionalLong currentTenant() {
        return BINDING.isBound() ? OptionalLong.of(BINDING.get().tenantId()) : OptionalLong.empty();
    }

    /** The acting user, or empty for system work such as background jobs. */
    public static OptionalLong currentUser() {
        if (!BINDING.isBound() || BINDING.get().userId() == null) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(BINDING.get().userId());
    }

    /**
     * Runs {@code operation} with {@code tenantId} bound and no acting user (system work); the
     * binding ends when it returns.
     */
    public static <T, X extends Throwable> T callWithTenant(long tenantId, ScopedValue.CallableOp<T, X> operation)
            throws X {
        return bind(new Binding(tenantId, null, null), operation);
    }

    /** The acting portal account (ADR-019), or empty for staff and system work. */
    public static OptionalLong currentPortalAccount() {
        if (!BINDING.isBound() || BINDING.get().portalAccountId() == null) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(BINDING.get().portalAccountId());
    }

    /** Runs {@code operation} on behalf of {@code userId} in {@code tenantId}. */
    public static <T, X extends Throwable> T callAsUser(long tenantId, long userId,
            ScopedValue.CallableOp<T, X> operation) throws X {
        return bind(new Binding(tenantId, userId, null), operation);
    }

    /** Runs {@code operation} on behalf of the portal account {@code portalAccountId} in {@code tenantId}. */
    public static <T, X extends Throwable> T callAsPortalAccount(long tenantId, long portalAccountId,
            ScopedValue.CallableOp<T, X> operation) throws X {
        return bind(new Binding(tenantId, null, portalAccountId), operation);
    }

    /** Binds the values and puts their ids into the log context (requirement 128) for the time of the operation. */
    private static <T, X extends Throwable> T bind(Binding binding, ScopedValue.CallableOp<T, X> operation) throws X {
        Map<String, String> context = new HashMap<>();
        context.put(LogContext.ORGANIZATION_ID, String.valueOf(binding.tenantId()));
        context.put(LogContext.USER_ID, binding.userId() == null ? null : String.valueOf(binding.userId()));
        context.put(LogContext.PORTAL_ACCOUNT_ID,
                binding.portalAccountId() == null ? null : String.valueOf(binding.portalAccountId()));
        return LogContext.with(context, () -> ScopedValue.where(BINDING, binding).call(operation));
    }
}
