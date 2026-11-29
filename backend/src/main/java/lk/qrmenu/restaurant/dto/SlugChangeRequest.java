package lk.qrmenu.restaurant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Request for {@code PUT /api/restaurants/me/slug} (RE-09, D-06). Carries optional
 * {@code version} for SEC-P3-02 optimistic-locking round-trip — see
 * {@link RestaurantProfileUpdateRequest} for the contract. */
public record SlugChangeRequest(
        Long version,
        @NotBlank @Size(min = 3, max = 60) String slug
) {}
