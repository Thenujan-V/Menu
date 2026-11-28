package lk.qrmenu.shared.tenancy;

import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.springframework.stereotype.Component;

/**
 * Hibernate 7 tenant identifier resolver. Returns the current {@link TenantContext} value.
 * When the context is empty we return a sentinel marker that triggers the AC3 guard: any
 * attempt to query a {@code @TenantId} entity without a tenant set will throw.
 *
 * NB: {@code @TenantId} in Hibernate 7 is a DISCRIMINATOR strategy (D-22) — it injects a
 * {@code restaurant_id = ?} predicate into every query on annotated entities, filled from
 * the identifier returned by this resolver.
 */
@Component
public class TenantIdResolver implements CurrentTenantIdentifierResolver<Long> {

    /** Marker used by {@link lk.qrmenu.shared.tenancy.TenantEnforcementInterceptor}. */
    public static final Long NO_TENANT = Long.MIN_VALUE;

    @Override
    public Long resolveCurrentTenantIdentifier() {
        Long t = TenantContext.get();
        if (t == null) {
            // Return a marker rather than null; the enforcement interceptor converts it to
            // a TenantNotResolvedException the moment a @TenantId query is issued (AC3).
            return NO_TENANT;
        }
        return t;
    }

    @Override
    public boolean validateExistingCurrentSessions() {
        return true;
    }

    @Override
    public boolean isRoot(Long tenantIdentifier) {
        // Platform-admin scope bypasses the tenant filter entirely.
        return TenantContext.PLATFORM.equals(tenantIdentifier);
    }
}
