package lk.qrmenu.shared.tenancy;

import lk.qrmenu.shared.exception.TenantNotResolvedException;

/**
 * Request-scoped tenant holder. Populated by the security / resolution filters,
 * cleared at the end of the request. The special sentinel {@link #PLATFORM} is used
 * for PLATFORM_ADMIN endpoints, which operate across tenants and bypass the @TenantId filter.
 *
 * Never trust a restaurant id taken from a request body/path alone. See docs/architecture.md section 3.1.
 */
public final class TenantContext {

    /** Sentinel for platform-admin scope (no @TenantId filter applied). */
    public static final Long PLATFORM = -1L;

    private static final ThreadLocal<Long> CURRENT = new ThreadLocal<>();

    private TenantContext() {}

    public static void set(Long restaurantId) {
        CURRENT.set(restaurantId);
    }

    public static Long get() {
        return CURRENT.get();
    }

    public static Long requireTenant() {
        Long id = CURRENT.get();
        if (id == null) {
            throw new TenantNotResolvedException("No tenant set on this request");
        }
        return id;
    }

    public static boolean isPlatform() {
        return PLATFORM.equals(CURRENT.get());
    }

    public static void clear() {
        CURRENT.remove();
    }
}
