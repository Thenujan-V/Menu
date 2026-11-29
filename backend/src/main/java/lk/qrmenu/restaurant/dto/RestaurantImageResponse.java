package lk.qrmenu.restaurant.dto;

/**
 * Response after a logo/cover upload (AC2). URL is a short-lived browser-fetchable link built by
 * the {@code StorageService}. Only the field matching {@code kind} is populated; the other is
 * null. The raw storage key is intentionally omitted.
 */
public record RestaurantImageResponse(
        String kind,          // "LOGO" | "COVER"
        String provider,      // LOCAL | S3 | AZURE_BLOB
        String logoUrl,
        String coverUrl,
        long bytes,
        String contentType
) {
    public static RestaurantImageResponse logo(String provider, String url, long bytes, String contentType) {
        return new RestaurantImageResponse("LOGO", provider, url, null, bytes, contentType);
    }
    public static RestaurantImageResponse cover(String provider, String url, long bytes, String contentType) {
        return new RestaurantImageResponse("COVER", provider, null, url, bytes, contentType);
    }
}
