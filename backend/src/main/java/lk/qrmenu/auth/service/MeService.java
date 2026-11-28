package lk.qrmenu.auth.service;

import lk.qrmenu.auth.config.StaffAuthenticationContext;
import lk.qrmenu.auth.dto.MeResponse;
import lk.qrmenu.restaurant.repository.RestaurantRepository;
import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import lk.qrmenu.tenant.service.MembershipService;
import lk.qrmenu.tenant.service.MembershipView;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Backs GET /api/me — returns the authenticated user + all their memberships (D-15).
 * Platform-admin flag mirrors the realm role carried on the JWT.
 */
@Service
public class MeService {

    private final MembershipService membershipService;
    private final RestaurantRepository restaurantRepository;

    public MeService(MembershipService membershipService, RestaurantRepository restaurantRepository) {
        this.membershipService = membershipService;
        this.restaurantRepository = restaurantRepository;
    }

    @Transactional(readOnly = true)
    public MeResponse me(StaffAuthenticationContext ctx) {
        if (ctx == null) {
            throw new AppException(ErrorCode.AUTH_REQUIRED, HttpStatus.UNAUTHORIZED, "Not authenticated");
        }
        List<MembershipView> memberships = membershipService.listMyMemberships(ctx.localUserId());
        List<MeResponse.MembershipDto> dto = memberships.stream()
                .map(m -> new MeResponse.MembershipDto(
                        m.restaurantPublicId(),
                        restaurantRepository.findById(m.restaurantId())
                                .map(r -> r.getName()).orElse(null),
                        m.role(),
                        m.status()
                ))
                .toList();
        return new MeResponse(
                ctx.keycloakSub(),
                ctx.email(),
                ctx.email(),               // displayName — Phase-2 proxy, Phase-3 adds display_name column
                ctx.platformAdmin(),
                dto
        );
    }
}
