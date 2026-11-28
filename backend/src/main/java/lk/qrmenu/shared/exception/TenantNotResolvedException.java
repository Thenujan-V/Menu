package lk.qrmenu.shared.exception;

/**
 * Thrown when a tenant-scoped repository runs without a tenant set in
 * {@code lk.qrmenu.shared.tenancy.TenantContext}. Also thrown by
 * {@code TenantContext.requireTenant()}. Mapped to {@code 403 TENANT_NOT_RESOLVED}.
 * See docs/features/01-foundation.md AC3.
 */
public class TenantNotResolvedException extends RuntimeException {
    public TenantNotResolvedException(String message) {
        super(message);
    }
}
