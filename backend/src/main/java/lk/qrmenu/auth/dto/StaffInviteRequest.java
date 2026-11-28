package lk.qrmenu.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record StaffInviteRequest(
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(max = 120) String displayName,
        @NotBlank String role          // OWNER|MANAGER|CASHIER|KITCHEN (validated in service)
) {}
