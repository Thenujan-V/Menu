package lk.qrmenu.restaurant.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lk.qrmenu.auth.config.StaffAuthenticationContext;
import lk.qrmenu.restaurant.dto.OpeningHoursRequest;
import lk.qrmenu.restaurant.dto.OpeningHoursResponse;
import lk.qrmenu.restaurant.dto.PreviewResponse;
import lk.qrmenu.restaurant.dto.PublishResponse;
import lk.qrmenu.restaurant.dto.RestaurantImageResponse;
import lk.qrmenu.restaurant.dto.RestaurantProfileResponse;
import lk.qrmenu.restaurant.dto.RestaurantProfileUpdateRequest;
import lk.qrmenu.restaurant.dto.SlugChangeRequest;
import lk.qrmenu.restaurant.dto.SlugChangeResponse;
import lk.qrmenu.restaurant.service.OpeningHoursService;
import lk.qrmenu.restaurant.service.PublishService;
import lk.qrmenu.restaurant.service.RestaurantImageService;
import lk.qrmenu.restaurant.service.RestaurantProfileService;
import lk.qrmenu.restaurant.service.SlugService;
import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * Controller for restaurant-owner self-service profile endpoints (feature 03). Every endpoint
 * requires an authenticated staff user with an {@code X-Restaurant-Id} resolved to an ACTIVE
 * membership. Mutating endpoints are additionally gated to OWNER/MANAGER via a role check in
 * each handler (we don't yet have Spring Security authorities mapped from the DB role; the
 * check is done inline and consistent with {@code StaffController}).
 *
 * <p>{@code @PreAuthorize("isAuthenticated()")} enforces the JWT chain; the real tenancy and
 * role gating happens against the {@link StaffAuthenticationContext} the filter attached.
 */
@RestController
@RequestMapping("/api/restaurants/me")
@PreAuthorize("isAuthenticated()")
public class RestaurantProfileController {

    private final RestaurantProfileService profileService;
    private final RestaurantImageService imageService;
    private final OpeningHoursService openingHoursService;
    private final SlugService slugService;
    private final PublishService publishService;

    public RestaurantProfileController(RestaurantProfileService profileService,
                                       RestaurantImageService imageService,
                                       OpeningHoursService openingHoursService,
                                       SlugService slugService,
                                       PublishService publishService) {
        this.profileService = profileService;
        this.imageService = imageService;
        this.openingHoursService = openingHoursService;
        this.slugService = slugService;
        this.publishService = publishService;
    }

    @GetMapping
    public RestaurantProfileResponse get(HttpServletRequest request) {
        StaffAuthenticationContext ctx = requireStaffWithTenant(request);
        return profileService.get(ctx.restaurantId());
    }

    @PutMapping
    public RestaurantProfileResponse update(HttpServletRequest request,
                                            @Valid @RequestBody RestaurantProfileUpdateRequest req) {
        StaffAuthenticationContext ctx = requireOwnerOrManager(request);
        return profileService.update(ctx.restaurantId(), ctx.localUserId(), req);
    }

    @PostMapping(path = "/logo")
    public RestaurantImageResponse uploadLogo(HttpServletRequest request,
                                              @RequestParam("file") MultipartFile file) throws IOException {
        StaffAuthenticationContext ctx = requireOwnerOrManager(request);
        return imageService.upload(ctx.restaurantId(), ctx.localUserId(),
                RestaurantImageService.Kind.LOGO, file.getBytes(), file.getContentType());
    }

    @PostMapping(path = "/cover")
    public RestaurantImageResponse uploadCover(HttpServletRequest request,
                                               @RequestParam("file") MultipartFile file) throws IOException {
        StaffAuthenticationContext ctx = requireOwnerOrManager(request);
        return imageService.upload(ctx.restaurantId(), ctx.localUserId(),
                RestaurantImageService.Kind.COVER, file.getBytes(), file.getContentType());
    }

    @PutMapping("/opening-hours")
    public OpeningHoursResponse replaceOpeningHours(HttpServletRequest request,
                                                    @Valid @RequestBody OpeningHoursRequest req) {
        StaffAuthenticationContext ctx = requireOwnerOrManager(request);
        return openingHoursService.replace(ctx.restaurantId(), ctx.localUserId(), req);
    }

    @GetMapping("/opening-hours")
    public OpeningHoursResponse getOpeningHours(HttpServletRequest request) {
        StaffAuthenticationContext ctx = requireStaffWithTenant(request);
        return openingHoursService.get(ctx.restaurantId());
    }

    @PutMapping("/slug")
    public SlugChangeResponse changeSlug(HttpServletRequest request,
                                         @Valid @RequestBody SlugChangeRequest req) {
        StaffAuthenticationContext ctx = requireOwnerOrManager(request);
        return slugService.changeSlug(ctx.restaurantId(), ctx.localUserId(), req.slug(), req.version());
    }

    @PostMapping("/publish")
    public PublishResponse publish(HttpServletRequest request) {
        StaffAuthenticationContext ctx = requireOwnerOrManager(request);
        return publishService.publish(ctx.restaurantId(), ctx.localUserId());
    }

    @PostMapping("/unpublish")
    public PublishResponse unpublish(HttpServletRequest request) {
        StaffAuthenticationContext ctx = requireOwnerOrManager(request);
        return publishService.unpublish(ctx.restaurantId(), ctx.localUserId());
    }

    @GetMapping("/preview")
    public PreviewResponse preview(HttpServletRequest request) {
        StaffAuthenticationContext ctx = requireStaffWithTenant(request);
        return profileService.preview(ctx.restaurantId());
    }

    // --- helpers ---

    private static StaffAuthenticationContext requireStaffWithTenant(HttpServletRequest request) {
        StaffAuthenticationContext c = (StaffAuthenticationContext)
                request.getAttribute(StaffAuthenticationContext.ATTR);
        if (c == null) {
            throw new AppException(ErrorCode.AUTH_REQUIRED, HttpStatus.UNAUTHORIZED, "Not authenticated");
        }
        if (c.restaurantId() == null) {
            throw new AppException(ErrorCode.TENANT_NOT_RESOLVED, HttpStatus.BAD_REQUEST,
                    "X-Restaurant-Id header is required");
        }
        return c;
    }

    private static StaffAuthenticationContext requireOwnerOrManager(HttpServletRequest request) {
        StaffAuthenticationContext c = requireStaffWithTenant(request);
        String role = c.role();
        if (!"OWNER".equals(role) && !"MANAGER".equals(role)) {
            throw new AppException(ErrorCode.ROLE_INSUFFICIENT, HttpStatus.FORBIDDEN,
                    "OWNER or MANAGER role required");
        }
        return c;
    }

}
