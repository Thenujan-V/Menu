package lk.qrmenu.auth.dto;

import java.util.List;

public record MeResponse(
        String sub,
        String email,
        String displayName,
        boolean platformAdmin,
        List<MembershipDto> memberships
) {
    public record MembershipDto(
            String restaurantId,       // ULID public_id
            String restaurantName,
            String role,
            String status
    ) {}
}
