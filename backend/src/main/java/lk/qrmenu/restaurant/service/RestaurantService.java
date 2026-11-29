package lk.qrmenu.restaurant.service;

import lk.qrmenu.restaurant.repository.RestaurantRepository;
import lk.qrmenu.shared.model.Restaurant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Module-level facade for the {@code restaurant} aggregate. Other modules must access
 * restaurants through this service (never {@link RestaurantRepository} directly), per the
 * cross-module rule in CLAUDE.md and enforced by {@code ModuleBoundariesTest}.
 */
@Service
public class RestaurantService {

    private final RestaurantRepository restaurantRepository;

    public RestaurantService(RestaurantRepository restaurantRepository) {
        this.restaurantRepository = restaurantRepository;
    }

    @Transactional(readOnly = true)
    public Optional<Restaurant> findById(Long id) {
        if (id == null) return Optional.empty();
        return restaurantRepository.findById(id);
    }

    @Transactional(readOnly = true)
    public Optional<Restaurant> findByPublicId(String publicId) {
        if (publicId == null) return Optional.empty();
        return restaurantRepository.findByPublicId(publicId);
    }

    @Transactional(readOnly = true)
    public boolean existsBySlug(String slug) {
        return slug != null && restaurantRepository.existsBySlug(slug);
    }

    @Transactional
    public Restaurant save(Restaurant restaurant) {
        return restaurantRepository.save(restaurant);
    }
}
