package lk.qrmenu.restaurant.repository;

import lk.qrmenu.shared.model.RestaurantOpeningHour;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface RestaurantOpeningHourRepository extends JpaRepository<RestaurantOpeningHour, Long> {

    /**
     * All opening-hour rows for the current tenant, ordered for stable response payloads.
     * The {@code @TenantId} filter injects {@code restaurant_id = ?} automatically (D-22);
     * we still accept the explicit argument to make tenant-cross-check tests trivial.
     */
    List<RestaurantOpeningHour> findAllByRestaurantIdOrderByDayOfWeekAscOpensAtAsc(Long restaurantId);

    /**
     * Bulk delete all rows for a tenant — used by the replace-all opening-hours semantics.
     * Runs under the current {@code TenantContext}; Hibernate adds the tenant predicate.
     */
    @Modifying
    @Query("delete from RestaurantOpeningHour h where h.restaurantId = :restaurantId")
    int deleteAllByRestaurantId(@Param("restaurantId") Long restaurantId);
}
