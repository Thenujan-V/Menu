package lk.qrmenu.restaurant.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Partial-update request for {@code PUT /api/restaurants/me}. Null means "leave untouched".
 *
 * <p>Slug is NOT part of this payload (RE-09 has its own endpoint). Publish/unpublish and
 * image uploads also have dedicated endpoints.
 */
public record RestaurantProfileUpdateRequest(
        @Size(max = 160) String name,
        String description,
        @Size(max = 500) String address,
        @Size(max = 32) String phone,
        @Email @Size(max = 255) String email,
        @Pattern(regexp = "^[A-Z]{3}$", message = "currency must be an ISO 4217 3-letter code") String currency,
        @Size(max = 16) String language,
        @Size(max = 64) String timezone,
        Boolean serviceChargeEnabled,
        @DecimalMin(value = "0.00") @DecimalMax(value = "100.00") BigDecimal serviceChargeRate,
        Boolean taxEnabled,
        @DecimalMin(value = "0.00") @DecimalMax(value = "100.00") BigDecimal taxRate,
        @Size(max = 40) String taxLabel,
        @Min(1) @Max(50) Integer maxPartiesPerTable,
        Boolean orderingEnabled,
        Boolean allowOrdersWhenClosed
) {}
