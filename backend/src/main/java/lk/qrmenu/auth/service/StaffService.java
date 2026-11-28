package lk.qrmenu.auth.service;

import lk.qrmenu.auth.config.StaffAuthenticationContext;
import lk.qrmenu.auth.dto.StaffDto;
import lk.qrmenu.auth.dto.StaffInviteRequest;
import lk.qrmenu.auth.dto.StaffPageResponse;
import lk.qrmenu.auth.dto.StaffUpdateRequest;
import lk.qrmenu.auth.exception.EmailTakenException;
import lk.qrmenu.auth.exception.LastOwnerException;
import lk.qrmenu.auth.exception.RoleEscalationException;
import lk.qrmenu.auth.exception.UpstreamUnavailableException;
import lk.qrmenu.auth.repository.UserRepository;
import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import lk.qrmenu.shared.model.RestaurantUser;
import lk.qrmenu.shared.model.User;
import lk.qrmenu.shared.service.AuditService;
import lk.qrmenu.tenant.repository.RestaurantUserRepository;
import lk.qrmenu.tenant.service.MembershipService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Staff management for a given restaurant (AU-06, AU-07, AC4, AC9).
 * <p>
 * All public methods take the caller's {@link StaffAuthenticationContext} (guaranteed non-null
 * on the authenticated path) so the role-escalation guards (AC9) and last-OWNER guard can be
 * enforced in a single place.
 */
@Service
public class StaffService {

    private static final Logger log = LoggerFactory.getLogger(StaffService.class);

    private final RestaurantUserRepository membershipRepository;
    private final UserRepository userRepository;
    private final IdentityProviderClient idp;
    private final MembershipService membershipService;
    private final AuditService auditService;

    public StaffService(RestaurantUserRepository membershipRepository,
                        UserRepository userRepository,
                        IdentityProviderClient idp,
                        MembershipService membershipService,
                        AuditService auditService) {
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.idp = idp;
        this.membershipService = membershipService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public StaffPageResponse list(StaffAuthenticationContext caller, int page, int size,
                                  String roleFilter, String statusFilter) {
        requireCallerRole(caller, RestaurantUser.Role.OWNER, RestaurantUser.Role.MANAGER,
                RestaurantUser.Role.CASHIER, RestaurantUser.Role.KITCHEN);

        List<RestaurantUser> rows = membershipRepository.findAllByRestaurantId(caller.restaurantId());
        List<RestaurantUser> filtered = new ArrayList<>(rows.size());
        for (RestaurantUser r : rows) {
            if (roleFilter != null && !roleFilter.isBlank()
                    && !r.getRole().name().equalsIgnoreCase(roleFilter)) continue;
            if (statusFilter != null && !statusFilter.isBlank()
                    && !r.getStatus().name().equalsIgnoreCase(normaliseStatus(statusFilter))) continue;
            filtered.add(r);
        }
        int from = Math.min(page * size, filtered.size());
        int to = Math.min(from + size, filtered.size());
        List<StaffDto> content = filtered.subList(from, to).stream()
                .map(this::toDto)
                .toList();
        int totalPages = size == 0 ? 0 : (int) Math.ceil((double) filtered.size() / size);
        return new StaffPageResponse(page, size, filtered.size(), totalPages, content);
    }

    @Transactional(readOnly = true)
    public StaffDto get(StaffAuthenticationContext caller, Long staffId) {
        requireCallerRole(caller, RestaurantUser.Role.OWNER, RestaurantUser.Role.MANAGER,
                RestaurantUser.Role.CASHIER, RestaurantUser.Role.KITCHEN);
        RestaurantUser row = loadMembership(caller.restaurantId(), staffId);
        return toDto(row);
    }

    /**
     * AU-06: create a Keycloak user with UPDATE_PASSWORD + VERIFY_EMAIL actions and attach a
     * membership. AC9: MANAGER can only create CASHIER/KITCHEN; OWNER can create any role.
     */
    @Transactional
    public StaffDto invite(StaffAuthenticationContext caller, StaffInviteRequest req) {
        requireCallerRole(caller, RestaurantUser.Role.OWNER, RestaurantUser.Role.MANAGER);

        RestaurantUser.Role targetRole = parseRole(req.role());
        enforceRoleEscalation(caller, targetRole);

        String email = req.email().trim().toLowerCase(Locale.ROOT);

        // If the user already exists in our DB, just attach a membership; otherwise create in KC first.
        Optional<User> existing = userRepository.findByEmail(email);
        User user;
        boolean createdInKeycloak = false;
        String keycloakSub = null;
        if (existing.isPresent()) {
            user = existing.get();
            // Reject if they already have a membership here.
            if (membershipRepository.findByRestaurantIdAndUserId(caller.restaurantId(), user.getId()).isPresent()) {
                throw new EmailTakenException();
            }
        } else {
            try {
                keycloakSub = idp.createUser(new IdentityProviderClient.CreateUserCommand(
                        email,
                        firstNameOf(req.displayName()),
                        lastNameOf(req.displayName()),
                        null,
                        true,
                        false,
                        List.of("UPDATE_PASSWORD", "VERIFY_EMAIL")
                ));
                createdInKeycloak = true;
                user = userRepository.save(User.create(keycloakSub, email, req.displayName()));
            } catch (IdentityProviderClient.EmailAlreadyExistsException e) {
                throw new EmailTakenException();
            } catch (IdentityProviderClient.IdentityProviderUnavailableException up) {
                throw new UpstreamUnavailableException("Identity provider unavailable");
            }
        }

        RestaurantUser membership = membershipRepository.save(RestaurantUser.create(
                caller.restaurantId(), user.getId(), targetRole, RestaurantUser.Status.ACTIVE
        ));

        // Fire execute-actions email outside the critical path — non-fatal on failure.
        try {
            if (createdInKeycloak) {
                idp.sendExecuteActionsEmail(keycloakSub, List.of("UPDATE_PASSWORD", "VERIFY_EMAIL"));
            }
        } catch (RuntimeException e) {
            log.warn("invite email send failed membershipId={}", membership.getId());
        }

        auditService.record(caller.restaurantId(), caller.localUserId(), "STAFF",
                "STAFF_INVITED", "RESTAURANT_USER", membership.getId(),
                "{\"role\":\"" + targetRole.name() + "\"}");
        membershipService.evict(user.getId(), caller.restaurantPublicId());

        return toDto(membership);
    }

    @Transactional
    public StaffDto update(StaffAuthenticationContext caller, Long staffId, StaffUpdateRequest req) {
        requireCallerRole(caller, RestaurantUser.Role.OWNER, RestaurantUser.Role.MANAGER);

        RestaurantUser target = loadMembership(caller.restaurantId(), staffId);

        // Role change
        if (req.role() != null && !req.role().isBlank()) {
            RestaurantUser.Role newRole = parseRole(req.role());
            enforceRoleEscalation(caller, newRole);
            // You can't demote the last active OWNER away from OWNER.
            if (target.getRole() == RestaurantUser.Role.OWNER && newRole != RestaurantUser.Role.OWNER) {
                ensureNotLastOwner(target);
            }
            // MANAGER cannot modify OWNER/MANAGER rows at all (AC9).
            if (caller.role().equals(RestaurantUser.Role.MANAGER.name())
                    && (target.getRole() == RestaurantUser.Role.OWNER
                            || target.getRole() == RestaurantUser.Role.MANAGER)) {
                throw new RoleEscalationException("MANAGER cannot modify OWNER/MANAGER memberships");
            }
            target.setRole(newRole);
            auditService.record(caller.restaurantId(), caller.localUserId(), "STAFF",
                    "STAFF_ROLE_CHANGED", "RESTAURANT_USER", target.getId(),
                    "{\"to\":\"" + newRole.name() + "\"}");
        }

        // Status change
        if (req.status() != null && !req.status().isBlank()) {
            RestaurantUser.Status newStatus = parseStatus(req.status());
            if (target.getStatus() != newStatus) {
                if (newStatus == RestaurantUser.Status.INACTIVE
                        && target.getRole() == RestaurantUser.Role.OWNER) {
                    ensureNotLastOwner(target);
                }
                target.setStatus(newStatus);
                // Reflect into Keycloak (AU-07). Best-effort but logged.
                User u = userRepository.findById(target.getUserId()).orElse(null);
                if (u != null) {
                    try {
                        if (newStatus == RestaurantUser.Status.INACTIVE) idp.disableUser(u.getKeycloakSub());
                        else idp.enableUser(u.getKeycloakSub());
                    } catch (RuntimeException e) {
                        log.warn("idp status propagation failed sub={}", u.getKeycloakSub());
                    }
                }
                auditService.record(caller.restaurantId(), caller.localUserId(), "STAFF",
                        newStatus == RestaurantUser.Status.INACTIVE ? "STAFF_DEACTIVATED" : "STAFF_ACTIVATED",
                        "RESTAURANT_USER", target.getId(), null);
            }
        }

        RestaurantUser saved = membershipRepository.save(target);
        // Evict membership cache so the next request sees the change (AU-07, AC5 upper bound).
        userRepository.findById(saved.getUserId()).ifPresent(u ->
                membershipService.evict(u.getId(), caller.restaurantPublicId()));
        return toDto(saved);
    }

    @Transactional
    public void deactivate(StaffAuthenticationContext caller, Long staffId) {
        requireCallerRole(caller, RestaurantUser.Role.OWNER, RestaurantUser.Role.MANAGER);
        RestaurantUser target = loadMembership(caller.restaurantId(), staffId);

        if (caller.role().equals(RestaurantUser.Role.MANAGER.name())
                && (target.getRole() == RestaurantUser.Role.OWNER
                        || target.getRole() == RestaurantUser.Role.MANAGER)) {
            throw new RoleEscalationException("MANAGER cannot deactivate OWNER/MANAGER memberships");
        }
        if (target.getRole() == RestaurantUser.Role.OWNER) {
            ensureNotLastOwner(target);
        }
        if (target.getStatus() == RestaurantUser.Status.INACTIVE) return;

        target.setStatus(RestaurantUser.Status.INACTIVE);
        membershipRepository.save(target);

        userRepository.findById(target.getUserId()).ifPresent(u -> {
            try { idp.disableUser(u.getKeycloakSub()); }
            catch (RuntimeException e) { log.warn("idp disable failed sub={}", u.getKeycloakSub()); }
            membershipService.evict(u.getId(), caller.restaurantPublicId());
        });

        auditService.record(caller.restaurantId(), caller.localUserId(), "STAFF",
                "STAFF_DEACTIVATED", "RESTAURANT_USER", target.getId(), null);
    }

    /** AU-06: re-send UPDATE_PASSWORD + VERIFY_EMAIL to an invited staff member. */
    @Transactional
    public void resendInvite(StaffAuthenticationContext caller, Long staffId) {
        requireCallerRole(caller, RestaurantUser.Role.OWNER, RestaurantUser.Role.MANAGER);
        RestaurantUser target = loadMembership(caller.restaurantId(), staffId);
        User u = userRepository.findById(target.getUserId())
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND,
                        HttpStatus.NOT_FOUND, "Staff user not found"));
        try {
            idp.sendExecuteActionsEmail(u.getKeycloakSub(), List.of("UPDATE_PASSWORD", "VERIFY_EMAIL"));
        } catch (RuntimeException e) {
            throw new UpstreamUnavailableException("Identity provider unavailable");
        }
        auditService.record(caller.restaurantId(), caller.localUserId(), "STAFF",
                "STAFF_INVITE_RESENT", "RESTAURANT_USER", target.getId(), null);
    }

    // --- helpers ---

    private RestaurantUser loadMembership(Long restaurantId, Long membershipId) {
        RestaurantUser row = membershipRepository.findById(membershipId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND,
                        HttpStatus.NOT_FOUND, "Staff member not found"));
        if (!row.getRestaurantId().equals(restaurantId)) {
            // Belongs to a different tenant — don't leak existence.
            throw new AppException(ErrorCode.RESOURCE_NOT_FOUND, HttpStatus.NOT_FOUND,
                    "Staff member not found");
        }
        return row;
    }

    private void requireCallerRole(StaffAuthenticationContext caller, RestaurantUser.Role... allowed) {
        if (caller == null || caller.role() == null) {
            throw new AppException(ErrorCode.ROLE_INSUFFICIENT, HttpStatus.FORBIDDEN,
                    "Membership required");
        }
        for (RestaurantUser.Role r : allowed) {
            if (r.name().equals(caller.role())) return;
        }
        throw new AppException(ErrorCode.ROLE_INSUFFICIENT, HttpStatus.FORBIDDEN,
                "Insufficient role for this operation");
    }

    /**
     * AC9: creating/promoting to a role at or above your own is forbidden.
     * OWNER can create any role (including OWNER). MANAGER can only create CASHIER/KITCHEN.
     */
    private void enforceRoleEscalation(StaffAuthenticationContext caller, RestaurantUser.Role target) {
        RestaurantUser.Role me = RestaurantUser.Role.valueOf(caller.role());
        if (me == RestaurantUser.Role.OWNER) return;
        // MANAGER: cannot create OWNER or MANAGER.
        if (target == RestaurantUser.Role.OWNER || target == RestaurantUser.Role.MANAGER) {
            throw new RoleEscalationException("MANAGER cannot assign " + target + " role");
        }
    }

    private void ensureNotLastOwner(RestaurantUser target) {
        long activeOwners = membershipRepository.countByRestaurantIdAndRoleAndStatus(
                target.getRestaurantId(), RestaurantUser.Role.OWNER, RestaurantUser.Status.ACTIVE);
        if (activeOwners <= 1) {
            throw new LastOwnerException();
        }
    }

    private StaffDto toDto(RestaurantUser row) {
        User u = userRepository.findById(row.getUserId()).orElse(null);
        return new StaffDto(
                String.valueOf(row.getId()),
                u == null ? null : u.getKeycloakSub(),
                u == null ? null : u.getEmail(),
                u == null ? null : u.getName(),
                row.getRole().name(),
                row.getStatus().name(),
                row.getCreatedAt()
        );
    }

    private static RestaurantUser.Role parseRole(String s) {
        try {
            return RestaurantUser.Role.valueOf(s.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, HttpStatus.BAD_REQUEST,
                    "Unknown role: " + s);
        }
    }

    /** Accepts {@code ACTIVE}, {@code INACTIVE}, and {@code DISABLED} (alias for INACTIVE). */
    private static RestaurantUser.Status parseStatus(String s) {
        String n = normaliseStatus(s);
        try {
            return RestaurantUser.Status.valueOf(n);
        } catch (IllegalArgumentException e) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, HttpStatus.BAD_REQUEST,
                    "Unknown status: " + s);
        }
    }

    private static String normaliseStatus(String s) {
        if (s == null) return null;
        String up = s.trim().toUpperCase(Locale.ROOT);
        if ("DISABLED".equals(up)) return "INACTIVE";
        return up;
    }

    private static String firstNameOf(String n) {
        if (n == null) return "";
        int sp = n.indexOf(' ');
        return sp < 0 ? n : n.substring(0, sp);
    }

    private static String lastNameOf(String n) {
        if (n == null) return "";
        int sp = n.indexOf(' ');
        return sp < 0 ? "" : n.substring(sp + 1).trim();
    }

}
