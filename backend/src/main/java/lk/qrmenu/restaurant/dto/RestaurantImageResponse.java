package lk.qrmenu.restaurant.dto;

/**
 * Response after a logo/cover upload (AC2). The URL is a short-lived browser-fetchable link
 * built by the {@code StorageService}. The raw storage key is intentionally omitted.
 */
public record RestaurantImageResponse(
        String kind,          // "LOGO" | "COVER"
        String provider,      // LOCAL | S3 | AZURE_BLOB
        String url,
        long bytes,
        String contentType
) {}
