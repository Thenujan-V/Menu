package lk.qrmenu.restaurant.service;

import lk.qrmenu.restaurant.dto.PublishResponse;
import lk.qrmenu.restaurant.exception.PublishRequirementsNotMetException;
import lk.qrmenu.restaurant.repository.RestaurantOpeningHourRepository;
import lk.qrmenu.restaurant.repository.RestaurantRepository;
import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import lk.qrmenu.shared.model.Restaurant;
import lk.qrmenu.shared.service.AuditService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Publish / unpublish (RE-10).
 *
 * <p>Phase-3 required checks: profile fields (name, description, currency, timezone), logo
 * + cover uploaded, opening hours configured for at least one day. The menu-related checks
 * (at least one active category + one available item) land with feature 04 — they're declared
 * here as a TODO and will be added by extending {@link #requirements()} without touching
 * callers.
 */
@Service
public class PublishService {

    private final RestaurantRepository restaurantRepository;
    private final RestaurantOpeningHourRepository hoursRepository;
    private final AuditService auditService;

    public PublishService(RestaurantRepository restaurantRepository,
                          RestaurantOpeningHourRepository hoursRepository,
                          AuditService auditService) {
        this.restaurantRepository = restaurantRepository;
        this.hoursRepository = hoursRepository;
        this.auditService = auditService;
    }

    /**
     * Extensible check list. Each entry maps the restaurant (and the current tenant) to a
     * missing-key string, or returns {@code null} when the check passes. Feature 04 adds
     * menu checks by appending to the returned list — do not inline these at call sites.
     */
    public List<Function<Context, String>> requirements() {
        List<Function<Context, String>> checks = new ArrayList<>();
        checks.add(c -> isBlank(c.restaurant.getName()) ? "profile.name" : null);
        checks.add(c -> isBlank(c.restaurant.getDescription()) ? "profile.description" : null);
        checks.add(c -> isBlank(c.restaurant.getCurrency()) ? "profile.currency" : null);
        checks.add(c -> isBlank(c.restaurant.getTimezone()) ? "profile.timezone" : null);
        checks.add(c -> c.restaurant.getLogoStorageKey() == null ? "branding.logo" : null);
        checks.add(c -> c.restaurant.getCoverStorageKey() == null ? "branding.cover" : null);
        checks.add(c -> c.openingHoursCount == 0 ? "openingHours" : null);
        // TODO(feature 04): add menu.categoryActive and menu.itemAvailable checks.
        return checks;
    }

    @Transactional(readOnly = true)
    public List<String> missingRequirements(Long restaurantId) {
        Restaurant r = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND,
                        HttpStatus.NOT_FOUND, "Restaurant not found"));
        int hoursCount = hoursRepository.findAllByRestaurantIdOrderByDayOfWeekAscOpensAtAsc(restaurantId).size();
        Context ctx = new Context(r, hoursCount);
        List<String> missing = new ArrayList<>();
        for (Function<Context, String> chk : requirements()) {
            String m = chk.apply(ctx);
            if (m != null) missing.add(m);
        }
        return missing;
    }

    @Transactional
    public PublishResponse publish(Long restaurantId, Long actorUserId) {
        List<String> missing = missingRequirements(restaurantId);
        if (!missing.isEmpty()) {
            throw new PublishRequirementsNotMetException(missing);
        }
        Restaurant r = restaurantRepository.findById(restaurantId).orElseThrow();
        if (!r.isPublished()) {
            r.publish();
            restaurantRepository.save(r);
            auditService.record(restaurantId, actorUserId, "STAFF",
                    "RESTAURANT_PUBLISHED", "RESTAURANT", restaurantId, null);
        }
        return new PublishResponse(true, r.getPublishedAt(), List.of());
    }

    @Transactional
    public PublishResponse unpublish(Long restaurantId, Long actorUserId) {
        Restaurant r = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND,
                        HttpStatus.NOT_FOUND, "Restaurant not found"));
        if (r.isPublished()) {
            r.unpublish();
            restaurantRepository.save(r);
            auditService.record(restaurantId, actorUserId, "STAFF",
                    "RESTAURANT_UNPUBLISHED", "RESTAURANT", restaurantId, null);
        }
        return new PublishResponse(false, null, List.of());
    }

    private static boolean isBlank(String s) { return s == null || s.trim().isEmpty(); }

    public record Context(Restaurant restaurant, int openingHoursCount) {}
}
