package lk.qrmenu.restaurant.repository;

import lk.qrmenu.shared.model.RestaurantSlugHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Reads / appends to {@code restaurant_slug_history} (RE-09, D-06).
 *
 * <p>Note: slug resolution from a public URL is cross-tenant. Callers that look up an
 * unknown slug must set {@link lk.qrmenu.shared.tenancy.TenantContext#PLATFORM} before
 * calling {@link #findBySlugAnyTenant(String)} because the entity is {@code @TenantId}-filtered.
 */
@Repository
public interface RestaurantSlugHistoryRepository extends JpaRepository<RestaurantSlugHistory, Long> {

    /**
     * Cross-tenant existence check — bypasses the {@code @TenantId} filter. Slug uniqueness is
     * platform-wide (D-06), so we must look across all tenants when deciding whether to accept
     * a candidate new slug.
     */
    @Query(value = "SELECT EXISTS (SELECT 1 FROM restaurant_slug_history WHERE slug = :slug)",
            nativeQuery = true)
    int existsBySlugAnyTenantAsInt(@Param("slug") String slug);

    default boolean existsBySlug(String slug) {
        return existsBySlugAnyTenantAsInt(slug) != 0;
    }

    /**
     * Cross-tenant lookup (bypasses the {@code @TenantId} filter via a native query). Used by
     * the public slug-redirect resolver which doesn't yet know the target tenant.
     */
    @Query(value = "SELECT * FROM restaurant_slug_history WHERE slug = :slug LIMIT 1", nativeQuery = true)
    Optional<RestaurantSlugHistory> findBySlugAnyTenant(@Param("slug") String slug);
}
