package lk.qrmenu.auth.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lk.qrmenu.auth.config.StaffAuthenticationContext;
import lk.qrmenu.auth.dto.StaffDto;
import lk.qrmenu.auth.dto.StaffInviteRequest;
import lk.qrmenu.auth.dto.StaffPageResponse;
import lk.qrmenu.auth.dto.StaffUpdateRequest;
import lk.qrmenu.auth.service.StaffService;
import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/staff")
public class StaffController {

    private final StaffService staffService;

    public StaffController(StaffService staffService) {
        this.staffService = staffService;
    }

    @GetMapping
    public StaffPageResponse list(HttpServletRequest request,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "20") int size,
                                  @RequestParam(required = false) String role,
                                  @RequestParam(required = false) String status) {
        return staffService.list(ctx(request), page, size, role, status);
    }

    @PostMapping
    public ResponseEntity<StaffDto> invite(HttpServletRequest request,
                                           @Valid @RequestBody StaffInviteRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(staffService.invite(ctx(request), req));
    }

    @GetMapping("/{staffId}")
    public StaffDto get(HttpServletRequest request, @PathVariable Long staffId) {
        return staffService.get(ctx(request), staffId);
    }

    @PatchMapping("/{staffId}")
    public StaffDto update(HttpServletRequest request, @PathVariable Long staffId,
                           @RequestBody StaffUpdateRequest req) {
        return staffService.update(ctx(request), staffId, req);
    }

    @DeleteMapping("/{staffId}")
    public ResponseEntity<Void> deactivate(HttpServletRequest request, @PathVariable Long staffId) {
        staffService.deactivate(ctx(request), staffId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{staffId}/resend-invite")
    public ResponseEntity<Void> resendInvite(HttpServletRequest request, @PathVariable Long staffId) {
        staffService.resendInvite(ctx(request), staffId);
        return ResponseEntity.accepted().build();
    }

    private static StaffAuthenticationContext ctx(HttpServletRequest request) {
        StaffAuthenticationContext c = (StaffAuthenticationContext)
                request.getAttribute(StaffAuthenticationContext.ATTR);
        if (c == null) {
            throw new AppException(ErrorCode.AUTH_REQUIRED, HttpStatus.UNAUTHORIZED, "Not authenticated");
        }
        if (c.restaurantId() == null) {
            throw new AppException(ErrorCode.TENANT_NOT_RESOLVED, HttpStatus.BAD_REQUEST,
                    "X-Restaurant-Id header is required for staff endpoints");
        }
        return c;
    }
}
