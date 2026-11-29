package lk.qrmenu.unit.restaurant;

import lk.qrmenu.restaurant.exception.PublishRequirementsNotMetException;
import lk.qrmenu.restaurant.repository.RestaurantOpeningHourRepository;
import lk.qrmenu.restaurant.repository.RestaurantRepository;
import lk.qrmenu.restaurant.service.PublishService;
import lk.qrmenu.shared.model.Restaurant;
import lk.qrmenu.shared.model.RestaurantOpeningHour;
import lk.qrmenu.shared.service.AuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Unit tests for RE-10 publish requirements. */
class PublishServiceTest {

    private RestaurantRepository restaurantRepo;
    private RestaurantOpeningHourRepository hoursRepo;
    private AuditService auditService;
    private PublishService svc;

    @BeforeEach
    void setup() {
        restaurantRepo = mock(RestaurantRepository.class);
        hoursRepo = mock(RestaurantOpeningHourRepository.class);
        auditService = mock(AuditService.class);
        svc = new PublishService(restaurantRepo, hoursRepo, auditService);
    }

    @Test
    void RE10_missingAllProfileFields_listedInOrder() {
        Restaurant r = Restaurant.create("01HZPUBTEST000000000000000", "", "slug-ok",
                Restaurant.Status.ACTIVE, null);
        // Blank timezone/currency not possible via create() defaults → force blanks manually.
        r.setDescription(null);
        r.setName(null);
        r.setCurrency(null);
        r.setTimezone(null);
        when(restaurantRepo.findById(1L)).thenReturn(Optional.of(r));
        when(hoursRepo.findAllByRestaurantIdOrderByDayOfWeekAscOpensAtAsc(1L)).thenReturn(List.of());

        assertThat(svc.missingRequirements(1L))
                .containsExactly("profile.name", "profile.description", "profile.currency",
                        "profile.timezone", "branding.logo", "branding.cover", "openingHours");
    }

    @Test
    void RE10_publishRefused_whenAnyRequirementMissing() {
        Restaurant r = fullyPopulatedRestaurant();
        r.setLogo(null, null); // missing logo
        when(restaurantRepo.findById(1L)).thenReturn(Optional.of(r));
        when(hoursRepo.findAllByRestaurantIdOrderByDayOfWeekAscOpensAtAsc(1L))
                .thenReturn(List.of(hours()));

        assertThatThrownBy(() -> svc.publish(1L, 42L))
                .isInstanceOf(PublishRequirementsNotMetException.class)
                .satisfies(ex -> assertThat(((PublishRequirementsNotMetException) ex).getMissing())
                        .containsExactly("branding.logo"));
    }

    @Test
    void RE10_publishSucceeds_whenAllRequirementsMet() {
        Restaurant r = fullyPopulatedRestaurant();
        when(restaurantRepo.findById(1L)).thenReturn(Optional.of(r));
        when(hoursRepo.findAllByRestaurantIdOrderByDayOfWeekAscOpensAtAsc(1L))
                .thenReturn(List.of(hours()));
        when(restaurantRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var resp = svc.publish(1L, 42L);
        assertThat(resp.published()).isTrue();
        assertThat(resp.publishedAt()).isNotNull();
        assertThat(resp.missing()).isEmpty();
        assertThat(r.isPublished()).isTrue();
    }

    @Test
    void RE10_unpublishIsIdempotent() {
        Restaurant r = fullyPopulatedRestaurant();
        when(restaurantRepo.findById(1L)).thenReturn(Optional.of(r));
        when(restaurantRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // Already unpublished → no state change.
        var resp = svc.unpublish(1L, 42L);
        assertThat(resp.published()).isFalse();
        assertThat(r.isPublished()).isFalse();
    }

    private static Restaurant fullyPopulatedRestaurant() {
        Restaurant r = Restaurant.create("01HZPUBTEST000000000000000", "The Place", "the-place",
                Restaurant.Status.ACTIVE, "Asia/Colombo");
        r.setDescription("A great place to eat");
        r.setCurrency("LKR");
        r.setLogo(Restaurant.StorageProvider.LOCAL, "key/logo.jpg");
        r.setCover(Restaurant.StorageProvider.LOCAL, "key/cover.jpg");
        return r;
    }

    private static RestaurantOpeningHour hours() {
        return RestaurantOpeningHour.create(1L, DayOfWeek.MONDAY,
                LocalTime.of(9, 0), LocalTime.of(17, 0), false, false);
    }
}
