package lk.qrmenu.restaurant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Request for {@code PUT /api/restaurants/me/slug} (RE-09, D-06). */
public record SlugChangeRequest(
        @NotBlank @Size(min = 3, max = 60) String slug
) {}
