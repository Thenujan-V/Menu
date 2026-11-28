package lk.qrmenu.restaurant.repository;

import lk.qrmenu.shared.model.Restaurant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface RestaurantRepository extends JpaRepository<Restaurant, Long> {

    Optional<Restaurant> findBySlug(String slug);

    Optional<Restaurant> findByPublicId(String publicId);

    boolean existsBySlug(String slug);
}
