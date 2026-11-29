package lk.qrmenu.shared.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

import java.time.Instant;

/**
 * Old-slug redirect row (RE-09, D-06). Append-only: a row is written once when a
 * restaurant renames its slug and is never mutated.
 *
 * <p>Tenant-scoped via Hibernate 7 {@link TenantId} on {@code restaurant_id} (D-22). Resolution
 * from an unknown slug (public redirect) is a cross-tenant platform lookup and must run with
 * {@code TenantContext.PLATFORM} set.
 */
@Entity
@Table(name = "restaurant_slug_history")
public class RestaurantSlugHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "restaurant_id", nullable = false, updatable = false)
    private Long restaurantId;

    @Column(name = "slug", nullable = false, length = 64, unique = true)
    private String slug;

    @Column(name = "retired_at", nullable = false)
    private Instant retiredAt = Instant.now();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected RestaurantSlugHistory() {}

    public static RestaurantSlugHistory create(Long restaurantId, String oldSlug) {
        RestaurantSlugHistory r = new RestaurantSlugHistory();
        r.restaurantId = restaurantId;
        r.slug = oldSlug;
        r.retiredAt = Instant.now();
        r.createdAt = r.retiredAt;
        return r;
    }

    public Long getId() { return id; }
    public Long getRestaurantId() { return restaurantId; }
    public String getSlug() { return slug; }
    public Instant getRetiredAt() { return retiredAt; }
    public Instant getCreatedAt() { return createdAt; }
}
