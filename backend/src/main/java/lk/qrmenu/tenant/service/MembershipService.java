package lk.qrmenu.tenant.service;

import lk.qrmenu.auth.service.UserService;
import lk.qrmenu.restaurant.service.RestaurantService;
import lk.qrmenu.shared.model.Restaurant;
import lk.qrmenu.shared.model.RestaurantUser;
import lk.qrmenu.shared.model.User;
import lk.qrmenu.tenant.repository.RestaurantUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Looks up active {@link RestaurantUser} memberships for the authenticated {@link User}, with a
 * 60-second Redis cache (feature 02-auth-tenancy). The DB is the authority; the cache only shaves
 * latency and is evicted on every membership write.
 * <p>
 * Also acts as the tenant module's cross-module facade for {@link RestaurantUser} entity access
 * so other modules do not reach into {@link RestaurantUserRepository} directly (CLAUDE.md
 * cross-module rule, enforced by {@code ModuleBoundariesTest}).
 * <p>
 * Never trust a restaurant id taken from a request header alone — this service validates that the
 * subject actually has an ACTIVE membership at that restaurant before returning (D-15, D-22).
 */
@Service
public class MembershipService {

    private static final Logger log = LoggerFactory.getLogger(MembershipService.class);

    /** Cache TTL per feature 02-auth-tenancy. */
    static final Duration CACHE_TTL = Duration.ofSeconds(60);

    private final UserService userService;
    private final RestaurantService restaurantService;
    private final RestaurantUserRepository membershipRepository;
    private final StringRedisTemplate redis;

    public MembershipService(UserService userService,
                             RestaurantService restaurantService,
                             RestaurantUserRepository membershipRepository,
                             StringRedisTemplate redis) {
        this.userService = userService;
        this.restaurantService = restaurantService;
        this.membershipRepository = membershipRepository;
        this.redis = redis;
    }

    /** Find (or lazily project from Keycloak sub) the local user row. */
    @Transactional(readOnly = true)
    public Optional<User> findLocalUser(String keycloakSub) {
        return userService.findByKeycloakSub(keycloakSub);
    }

    /** List of ACTIVE memberships for /api/me. Not cached per-sub to keep the cache keyspace bounded. */
    @Transactional(readOnly = true)
    public List<MembershipView> listMyMemberships(Long userId) {
        List<RestaurantUser> rows = membershipRepository.findAllByUserId(userId);
        return rows.stream()
                .map(this::toView)
                .toList();
    }

    /**
     * Resolve the membership of a user at a given restaurant (looked up by public id).
     * Returns empty when the user is not a member, the restaurant doesn't exist, or either
     * is disabled/inactive.
     * <p>
     * Read path: Redis first, DB on miss.
     */
    @Transactional(readOnly = true)
    public Optional<MembershipView> resolveActiveMembership(Long userId, String restaurantPublicId) {
        if (userId == null || restaurantPublicId == null) return Optional.empty();

        String cacheKey = cacheKey(userId, restaurantPublicId);
        String cached = safeRedisGet(cacheKey);
        if (cached != null) {
            MembershipView parsed = decode(cached);
            if (parsed == null) return Optional.empty();
            if (!parsed.isActive()) return Optional.empty();
            return Optional.of(parsed);
        }

        Optional<Restaurant> r = restaurantService.findByPublicId(restaurantPublicId);
        if (r.isEmpty()) return Optional.empty();
        Restaurant restaurant = r.get();

        Optional<RestaurantUser> m = membershipRepository.findByRestaurantIdAndUserId(
                restaurant.getId(), userId);
        if (m.isEmpty()) {
            safeRedisSet(cacheKey, "MISS", CACHE_TTL);
            return Optional.empty();
        }

        RestaurantUser row = m.get();
        if (row.getStatus() != RestaurantUser.Status.ACTIVE) {
            MembershipView inactive = new MembershipView(row.getId(), userId, restaurant.getId(),
                    restaurantPublicId, row.getRole().name(), row.getStatus().name(),
                    restaurant.getStatus().name());
            safeRedisSet(cacheKey, encode(inactive), CACHE_TTL);
            return Optional.empty();
        }

        MembershipView v = new MembershipView(row.getId(), userId, restaurant.getId(),
                restaurantPublicId, row.getRole().name(), row.getStatus().name(),
                restaurant.getStatus().name());
        safeRedisSet(cacheKey, encode(v), CACHE_TTL);
        return Optional.of(v);
    }

    /** Evict every cache entry for a (user, restaurant) pair. Called on membership writes. */
    public void evict(Long userId, String restaurantPublicId) {
        if (userId == null || restaurantPublicId == null) return;
        try {
            redis.delete(cacheKey(userId, restaurantPublicId));
        } catch (RuntimeException e) {
            log.debug("redis evict failed (ignored) key={} err={}", cacheKey(userId, restaurantPublicId), e.getMessage());
        }
    }

    // ----- Cross-module entity facade (used by auth.*Service) -------------------------------

    @Transactional(readOnly = true)
    public Optional<RestaurantUser> findMembershipById(Long id) {
        if (id == null) return Optional.empty();
        return membershipRepository.findById(id);
    }

    @Transactional(readOnly = true)
    public Optional<RestaurantUser> findMembershipByRestaurantIdAndUserId(Long restaurantId, Long userId) {
        if (restaurantId == null || userId == null) return Optional.empty();
        return membershipRepository.findByRestaurantIdAndUserId(restaurantId, userId);
    }

    @Transactional(readOnly = true)
    public List<RestaurantUser> findMembershipsByRestaurantId(Long restaurantId) {
        return membershipRepository.findAllByRestaurantId(restaurantId);
    }

    @Transactional(readOnly = true)
    public long countMembershipsByRestaurantIdAndRoleAndStatus(
            Long restaurantId, RestaurantUser.Role role, RestaurantUser.Status status) {
        return membershipRepository.countByRestaurantIdAndRoleAndStatus(restaurantId, role, status);
    }

    @Transactional
    public RestaurantUser saveMembership(RestaurantUser membership) {
        return membershipRepository.save(membership);
    }

    // ----- internals ------------------------------------------------------------------------

    private MembershipView toView(RestaurantUser r) {
        Restaurant restaurant = restaurantService.findById(r.getRestaurantId()).orElse(null);
        return new MembershipView(
                r.getId(),
                r.getUserId(),
                r.getRestaurantId(),
                restaurant == null ? null : restaurant.getPublicId(),
                r.getRole().name(),
                r.getStatus().name(),
                restaurant == null ? null : restaurant.getStatus().name()
        );
    }

    private static String cacheKey(Long userId, String restaurantPublicId) {
        return "membership:" + userId + ":" + restaurantPublicId;
    }

    private String safeRedisGet(String key) {
        try {
            return redis.opsForValue().get(key);
        } catch (RuntimeException e) {
            log.debug("redis get failed (fallthrough) key={} err={}", key, e.getMessage());
            return null;
        }
    }

    private void safeRedisSet(String key, String value, Duration ttl) {
        try {
            redis.opsForValue().set(key, value, ttl);
        } catch (RuntimeException e) {
            log.debug("redis set failed (ignored) key={} err={}", key, e.getMessage());
        }
    }

    /**
     * Encode a view as pipe-separated text. Kept simple to avoid introducing a JSON mapper here
     * (the shared Jackson is Jackson 3; this path is latency-critical and used by every request).
     */
    private static String encode(MembershipView v) {
        return String.join("|",
                String.valueOf(v.membershipId()),
                String.valueOf(v.userId()),
                String.valueOf(v.restaurantId()),
                v.restaurantPublicId() == null ? "" : v.restaurantPublicId(),
                v.role() == null ? "" : v.role(),
                v.status() == null ? "" : v.status(),
                v.restaurantStatus() == null ? "" : v.restaurantStatus());
    }

    private static MembershipView decode(String s) {
        if (s == null || "MISS".equals(s)) return null;
        String[] parts = s.split("\\|", -1);
        if (parts.length < 7) return null;
        try {
            return new MembershipView(
                    Long.parseLong(parts[0]),
                    Long.parseLong(parts[1]),
                    Long.parseLong(parts[2]),
                    parts[3].isEmpty() ? null : parts[3],
                    parts[4].isEmpty() ? null : parts[4],
                    parts[5].isEmpty() ? null : parts[5],
                    parts[6].isEmpty() ? null : parts[6]
            );
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
