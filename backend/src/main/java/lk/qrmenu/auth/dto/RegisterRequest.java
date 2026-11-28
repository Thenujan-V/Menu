package lk.qrmenu.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * POST /api/auth/register body. Matches {@code RegisterRequest} in docs/api/openapi.yaml.
 */
public record RegisterRequest(
        @NotBlank @Size(max = 120) String ownerName,
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(min = 10, max = 128) String password,
        @Size(max = 32) String phone,
        @NotBlank @Size(max = 160) String restaurantName,
        @Size(max = 500) String address,
        @Pattern(regexp = "^[a-z0-9-]+$") @Size(min = 3, max = 64) String slug,
        @Size(max = 64) String timezone,
        @Size(min = 3, max = 3) String currency
) {}
