package lk.qrmenu.restaurant.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Full response for {@code GET /api/restaurants/me}. Fields mirror {@code restaurants} columns
 * from migration V7; secrets (storage keys) are never exposed directly — the URL builder in
 * the storage service renders signed/short-lived URLs instead.
 */
public record RestaurantProfileResponse(
        String publicId,
        String slug,
        String name,
        String description,
        String address,
        String phone,
        String email,
        String currency,
        String language,
        String timezone,
        String logoUrl,
        String coverUrl,
        boolean serviceChargeEnabled,
        BigDecimal serviceChargeRate,
        boolean taxEnabled,
        BigDecimal taxRate,
        String taxLabel,
        int maxPartiesPerTable,
        boolean orderingEnabled,
        boolean allowOrdersWhenClosed,
        boolean published,
        Instant publishedAt,
        String status,
        Instant createdAt,
        Instant updatedAt,
        Long version
) {}
