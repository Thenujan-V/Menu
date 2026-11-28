package lk.qrmenu.shared.tenancy;

import org.hibernate.cfg.AvailableSettings;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wires the multi-tenant discriminator strategy (D-22) into Hibernate.
 * {@link TenantIdResolver} supplies the current tenant; {@link TenantEnforcementInterceptor}
 * fails fast if any tenant-scoped entity is touched without one (AC3).
 */
@Configuration
public class TenancyConfig {

    @Bean
    public HibernatePropertiesCustomizer tenantHibernateCustomizer(TenantIdResolver resolver) {
        return props -> {
            props.put(AvailableSettings.MULTI_TENANT_IDENTIFIER_RESOLVER, resolver);
            // Session-scoped interceptor so each Hibernate session gets a fresh one.
            props.put(AvailableSettings.SESSION_SCOPED_INTERCEPTOR, TenantEnforcementInterceptor.class.getName());
        };
    }
}
