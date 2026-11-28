package lk.qrmenu.shared.tenancy;

import lk.qrmenu.shared.exception.TenantNotResolvedException;
import org.hibernate.Interceptor;
import org.hibernate.type.Type;

/**
 * Hibernate {@link Interceptor} that detects any load/insert of a tenant-scoped entity
 * (annotated with {@link org.hibernate.annotations.TenantId}) issued while the tenant
 * context is unset — see AC3 of feature 01-foundation.
 *
 * Hibernate 7 populates {@code restaurant_id} from {@link TenantIdResolver#resolveCurrentTenantIdentifier()}
 * before every operation on a {@code @TenantId} entity, so we check the resolved value here.
 */
public class TenantEnforcementInterceptor implements Interceptor {

    @Override
    public boolean onLoad(Object entity, Object id, Object[] state, String[] propertyNames, Type[] types) {
        checkTenantScoped(entity);
        return false;
    }

    @Override
    public boolean onPersist(Object entity, Object id, Object[] state,
                             String[] propertyNames, Type[] types) {
        checkTenantScoped(entity);
        return false;
    }

    @Override
    public boolean onFlushDirty(Object entity, Object id, Object[] currentState,
                                Object[] previousState, String[] propertyNames, Type[] types) {
        checkTenantScoped(entity);
        return false;
    }

    private void checkTenantScoped(Object entity) {
        if (entity == null) return;
        if (!hasTenantId(entity.getClass())) return;
        if (TenantContext.get() == null) {
            throw new TenantNotResolvedException(
                    "Access to tenant-scoped entity " + entity.getClass().getSimpleName()
                            + " without TenantContext");
        }
    }

    private static boolean hasTenantId(Class<?> type) {
        for (var f : type.getDeclaredFields()) {
            if (f.isAnnotationPresent(org.hibernate.annotations.TenantId.class)) {
                return true;
            }
        }
        return type.getSuperclass() != null && hasTenantId(type.getSuperclass());
    }
}
