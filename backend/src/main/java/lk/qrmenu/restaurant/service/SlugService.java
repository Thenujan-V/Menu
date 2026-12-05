package lk.qrmenu.restaurant.service;

import lk.qrmenu.restaurant.config.ReservedSlugs;
import lk.qrmenu.restaurant.dto.SlugChangeResponse;
import lk.qrmenu.restaurant.exception.SlugInUseException;
import lk.qrmenu.restaurant.exception.SlugReservedException;
import lk.qrmenu.restaurant.repository.RestaurantRepository;
import lk.qrmenu.restaurant.repository.RestaurantSlugHistoryRepository;
import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import lk.qrmenu.shared.model.Restaurant;
import lk.qrmenu.shared.model.RestaurantSlugHistory;
import lk.qrmenu.shared.service.AuditService;
import lk.qrmenu.shared.tenancy.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Slug change + resolution service (RE-09, D-06).
 *
 * <p>Normalisation: trim + lowercase. Validation regex is {@code ^[a-z0-9-]{3,60}$}.
 * Reserved words are rejected via {@link ReservedSlugs}. Uniqueness is DB-backed through
 * {@code UNIQUE(slug)} on both {@code restaurants} and {@code restaurant_slug_history}; a
 * {@link DataIntegrityViolationException} is caught and remapped to {@link SlugInUseException}.
 */
@Service
public class SlugService {

    private static final Logger log = LoggerFactory.getLogger(SlugService.class);
    public static final Pattern SLUG_PATTERN = Pattern.compile("^[a-z0-9-]{3,60}$");

    private static final ObjectMapper AUDIT_MAPPER = new ObjectMapper();

    private final RestaurantRepository restaurantRepository;
    private final RestaurantSlugHistoryRepository historyRepository;
    private final ReservedSlugs reservedSlugs;
    private final AuditService auditService;

    public SlugService(RestaurantRepository restaurantRepository,
                       RestaurantSlugHistoryRepository historyRepository,
                       ReservedSlugs reservedSlugs,
                       AuditService auditService) {
        this.restaurantRepository = restaurantRepository;
        this.historyRepository = historyRepository;
        this.reservedSlugs = reservedSlugs;
        this.auditService = auditService;
    }

    /**
     * Normalise + validate a candidate slug. Throws on failure; returns the normalised form
     * on success. Pure function — safe to use from unit tests.
     */
    public String normaliseAndValidate(String raw) {
        if (raw == null) {
            throw new AppException(ErrorCode.SLUG_INVALID, HttpStatus.UNPROCESSABLE_ENTITY,
                    "slug required");
        }
        // Trim only. Do NOT silently lowercase — spec says "lowercase [a-z0-9-]{3,60}",
        // so uppercase input is a client-side bug and must surface as 422, not be papered over.
        String n = raw.trim();
        if (!SLUG_PATTERN.matcher(n).matches()) {
            throw new AppException(ErrorCode.SLUG_INVALID, HttpStatus.UNPROCESSABLE_ENTITY,
                    "slug must match " + SLUG_PATTERN.pattern());
        }
        if (reservedSlugs.isReserved(n)) {
            throw new SlugReservedException(n);
        }
        return n;
    }

    /**
     * Rename a restaurant's slug. Same-transaction: insert old slug into history, update the
     * restaurant row. DB uniqueness catches cross-tenant conflicts. Audited.
     */
    @Transactional
    public SlugChangeResponse changeSlug(Long restaurantId, Long actorUserId, String rawNewSlug) {
        return changeSlug(restaurantId, actorUserId, rawNewSlug, null);
    }

    /** As above, with optional client-supplied version for SEC-P3-02 OCC round-trip. */
    @Transactional
    public SlugChangeResponse changeSlug(Long restaurantId, Long actorUserId, String rawNewSlug,
                                         Long expectedVersion) {
        String newSlug = normaliseAndValidate(rawNewSlug);

        Restaurant restaurant = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND,
                        HttpStatus.NOT_FOUND, "Restaurant not found"));

        if (expectedVersion != null && !expectedVersion.equals(restaurant.getVersion())) {
            throw new org.springframework.orm.ObjectOptimisticLockingFailureException(
                    Restaurant.class, restaurantId);
        }

        String oldSlug = restaurant.getSlug();
        if (newSlug.equals(oldSlug)) {
            // No-op — still return 200 with same values. Not audited.
            return new SlugChangeResponse(oldSlug, null);
        }

        // Pre-flight checks (cheaper, nicer error messages). Not authoritative — the UNIQUEs are.
        if (restaurantRepository.existsBySlug(newSlug) || historyRepository.existsBySlug(newSlug)) {
            throw new SlugInUseException(newSlug);
        }

        try {
            historyRepository.save(RestaurantSlugHistory.create(restaurantId, oldSlug));
            restaurant.setSlug(newSlug);
            restaurantRepository.save(restaurant);
        } catch (DataIntegrityViolationException dive) {
            // DB caught the race: either `restaurants.slug` or `history.slug` UNIQUE tripped.
            log.info("slug-rename conflict restaurantId={} newSlug={}", restaurantId, newSlug);
            throw new SlugInUseException(newSlug);
        }

        // SEC-P3-03: use Jackson to serialise the audit payload so values containing quotes,
        // backslashes, or control chars can't break downstream JSON parsers or forge log lines.
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("from", oldSlug);
        payload.put("to", newSlug);
        auditService.record(restaurantId, actorUserId, "STAFF",
                "RESTAURANT_SLUG_CHANGED", "RESTAURANT", restaurantId,
                AUDIT_MAPPER.writeValueAsString(payload));

        log.info("slug-changed restaurantId={} from={} to={}", restaurantId, oldSlug, newSlug);
        return new SlugChangeResponse(newSlug, oldSlug);
    }

    /**
     * Resolve a URL slug (current or historical) to a restaurant. Caller is expected to
     * handle the "redirect to current" case by comparing {@link Restaurant#getSlug()} with
     * the input. Cross-tenant: uses the native-query path on the history table.
     */
    @Transactional(readOnly = true)
    public Optional<Restaurant> resolveSlug(String rawSlug) {
        if (rawSlug == null || rawSlug.isBlank()) return Optional.empty();
        String s = rawSlug.trim().toLowerCase(Locale.ROOT);

        // SEC-P3-04: this is a cross-tenant lookup by design (platform-wide slug uniqueness).
        // Run it under the PLATFORM sentinel so Hibernate's @TenantId filter is a no-op even
        // if a future refactor swaps the native query for JPQL/derived queries, and to make
        // the cross-tenant intent explicit in the audit trail.
        Long previousTenant = TenantContext.get();
        TenantContext.set(TenantContext.PLATFORM);
        try {
            Optional<Restaurant> current = restaurantRepository.findBySlug(s);
            if (current.isPresent()) return current;

            return historyRepository.findBySlugAnyTenant(s)
                    .flatMap(h -> restaurantRepository.findById(h.getRestaurantId()));
        } finally {
            if (previousTenant == null) TenantContext.clear();
            else TenantContext.set(previousTenant);
        }
    }

}
