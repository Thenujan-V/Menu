package lk.qrmenu.tenant.repository;

import lk.qrmenu.shared.model.RestaurantUser;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RestaurantUserRepository extends JpaRepository<RestaurantUser, Long> {

    Optional<RestaurantUser> findByRestaurantIdAndUserId(Long restaurantId, Long userId);

    List<RestaurantUser> findAllByUserId(Long userId);

    List<RestaurantUser> findAllByRestaurantId(Long restaurantId);

    long countByRestaurantIdAndRoleAndStatus(Long restaurantId, RestaurantUser.Role role, RestaurantUser.Status status);
}
