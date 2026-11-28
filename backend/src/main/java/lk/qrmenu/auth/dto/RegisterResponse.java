package lk.qrmenu.auth.dto;

public record RegisterResponse(
        String restaurantPublicId,
        String status,
        boolean verifyEmailSent
) {}
