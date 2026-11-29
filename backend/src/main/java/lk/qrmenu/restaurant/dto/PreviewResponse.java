package lk.qrmenu.restaurant.dto;

import java.util.List;

/**
 * Staff-authenticated preview of the restaurant's public-facing profile. For Phase 3 the
 * menu section is a stub ({@code hasMenu=false}, empty list) — feature 04 fills it in.
 */
public record PreviewResponse(
        RestaurantProfileResponse profile,
        boolean hasMenu,
        List<String> notes               // e.g. "menu empty (feature 04)", "unpublished"
) {}
