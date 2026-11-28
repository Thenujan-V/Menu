package lk.qrmenu.unit.shared.tenancy;

import lk.qrmenu.shared.exception.TenantNotResolvedException;
import lk.qrmenu.shared.tenancy.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantContextTest {

    @AfterEach
    void clear() { TenantContext.clear(); }

    @Test
    void requireTenant_throwsWhenEmpty() {
        TenantContext.clear();
        assertThatThrownBy(TenantContext::requireTenant)
                .isInstanceOf(TenantNotResolvedException.class);
    }

    @Test
    void requireTenant_returnsSetValue() {
        TenantContext.set(42L);
        assertThat(TenantContext.requireTenant()).isEqualTo(42L);
    }

    @Test
    void platformSentinel() {
        TenantContext.set(TenantContext.PLATFORM);
        assertThat(TenantContext.isPlatform()).isTrue();
        assertThat(TenantContext.get()).isEqualTo(TenantContext.PLATFORM);
    }
}
