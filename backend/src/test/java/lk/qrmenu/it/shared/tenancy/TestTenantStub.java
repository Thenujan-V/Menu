package lk.qrmenu.it.shared.tenancy;

import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;

/**
 * Test-only entity to exercise the Hibernate @TenantId discriminator and
 * the TenantEnforcementInterceptor. Never used in production code.
 */
@Entity
@Table(name = "test_tenant_stub")
public class TestTenantStub {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "restaurant_id", nullable = false)
    private Long restaurantId;

    @Column(name = "name", nullable = false)
    private String name;

    protected TestTenantStub() {}

    public TestTenantStub(String name) {
        this.name = name;
    }

    public Long getId() { return id; }
    public Long getRestaurantId() { return restaurantId; }
    public String getName() { return name; }
}
