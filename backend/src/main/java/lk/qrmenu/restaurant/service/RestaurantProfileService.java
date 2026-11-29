package lk.qrmenu.restaurant.service;

import lk.qrmenu.restaurant.dto.PreviewResponse;
import lk.qrmenu.restaurant.dto.RestaurantProfileResponse;
import lk.qrmenu.restaurant.dto.RestaurantProfileUpdateRequest;
import lk.qrmenu.restaurant.repository.RestaurantRepository;
import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import lk.qrmenu.shared.model.Restaurant;
import lk.qrmenu.shared.service.AuditService;
import lk.qrmenu.shared.storage.StorageService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.zone.ZoneRulesException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * GET/PUT restaurant profile (RE-01..RE-08). Audits every mutation with a before/after diff
 * of changed fields (AC1). Slug change, image upload and publish are handled by dedicated
 * services; this one does scalar fields and tax/service-charge toggles.
 */
@Service
public class RestaurantProfileService {

    private static final Duration IMAGE_URL_TTL = Duration.ofMinutes(15);

    private final RestaurantRepository restaurantRepository;
    private final StorageService storageService;
    private final AuditService auditService;

    public RestaurantProfileService(RestaurantRepository restaurantRepository,
                                    StorageService storageService,
                                    AuditService auditService) {
        this.restaurantRepository = restaurantRepository;
        this.storageService = storageService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public RestaurantProfileResponse get(Long restaurantId) {
        Restaurant r = load(restaurantId);
        return toDto(r);
    }

    @Transactional
    public RestaurantProfileResponse update(Long restaurantId, Long actorUserId,
                                            RestaurantProfileUpdateRequest req) {
        Restaurant r = load(restaurantId);
        // SEC-P3-02: client-supplied version must match the current row. If omitted, the
        // server-side @Version still catches concurrent flushes, but the client forgoes
        // the ability to detect that its view is stale.
        if (req.version() != null && !req.version().equals(r.getVersion())) {
            throw new org.springframework.orm.ObjectOptimisticLockingFailureException(
                    Restaurant.class, restaurantId);
        }
        Map<String, Object[]> diff = new LinkedHashMap<>();  // field → [before, after]

        if (req.name() != null && !req.name().equals(r.getName())) {
            diff.put("name", new Object[]{r.getName(), req.name()});
            r.setName(req.name());
        }
        if (req.description() != null && !Objects.equals(req.description(), r.getDescription())) {
            diff.put("description", new Object[]{abbreviate(r.getDescription()), abbreviate(req.description())});
            r.setDescription(req.description());
        }
        if (req.address() != null && !Objects.equals(req.address(), r.getAddress())) {
            diff.put("address", new Object[]{r.getAddress(), req.address()});
            r.setAddress(req.address());
        }
        if (req.phone() != null && !Objects.equals(req.phone(), r.getPhone())) {
            diff.put("phone", new Object[]{r.getPhone(), req.phone()});
            r.setPhone(req.phone());
        }
        if (req.email() != null && !Objects.equals(req.email(), r.getEmail())) {
            diff.put("email", new Object[]{r.getEmail(), req.email()});
            r.setEmail(req.email());
        }
        if (req.currency() != null && !req.currency().equals(r.getCurrency())) {
            diff.put("currency", new Object[]{r.getCurrency(), req.currency()});
            r.setCurrency(req.currency());
        }
        if (req.language() != null && !req.language().equals(r.getLanguage())) {
            diff.put("language", new Object[]{r.getLanguage(), req.language()});
            r.setLanguage(req.language());
        }
        if (req.timezone() != null && !req.timezone().equals(r.getTimezone())) {
            // Validate IANA zone id up-front to spare a DB round-trip later.
            try { ZoneId.of(req.timezone()); } catch (java.time.DateTimeException e) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, HttpStatus.BAD_REQUEST,
                        "timezone is not a valid IANA zone id");
            }
            diff.put("timezone", new Object[]{r.getTimezone(), req.timezone()});
            r.setTimezone(req.timezone());
        }
        if (req.serviceChargeEnabled() != null && req.serviceChargeEnabled() != r.isServiceChargeEnabled()) {
            diff.put("serviceChargeEnabled", new Object[]{r.isServiceChargeEnabled(), req.serviceChargeEnabled()});
            r.setServiceChargeEnabled(req.serviceChargeEnabled());
        }
        if (req.serviceChargeRate() != null && req.serviceChargeRate().compareTo(r.getServiceChargeRate()) != 0) {
            diff.put("serviceChargeRate", new Object[]{r.getServiceChargeRate(), req.serviceChargeRate()});
            r.setServiceChargeRate(scale2(req.serviceChargeRate()));
        }
        if (req.taxEnabled() != null && req.taxEnabled() != r.isTaxEnabled()) {
            diff.put("taxEnabled", new Object[]{r.isTaxEnabled(), req.taxEnabled()});
            r.setTaxEnabled(req.taxEnabled());
        }
        if (req.taxRate() != null && req.taxRate().compareTo(r.getTaxRate()) != 0) {
            diff.put("taxRate", new Object[]{r.getTaxRate(), req.taxRate()});
            r.setTaxRate(scale2(req.taxRate()));
        }
        if (req.taxLabel() != null && !req.taxLabel().equals(r.getTaxLabel())) {
            diff.put("taxLabel", new Object[]{r.getTaxLabel(), req.taxLabel()});
            r.setTaxLabel(req.taxLabel());
        }
        if (req.maxPartiesPerTable() != null && req.maxPartiesPerTable() != r.getMaxPartiesPerTable()) {
            diff.put("maxPartiesPerTable", new Object[]{r.getMaxPartiesPerTable(), req.maxPartiesPerTable()});
            r.setMaxPartiesPerTable(req.maxPartiesPerTable());
        }
        if (req.orderingEnabled() != null && req.orderingEnabled() != r.isOrderingEnabled()) {
            diff.put("orderingEnabled", new Object[]{r.isOrderingEnabled(), req.orderingEnabled()});
            r.setOrderingEnabled(req.orderingEnabled());
        }
        if (req.allowOrdersWhenClosed() != null && req.allowOrdersWhenClosed() != r.isAllowOrdersWhenClosed()) {
            diff.put("allowOrdersWhenClosed",
                    new Object[]{r.isAllowOrdersWhenClosed(), req.allowOrdersWhenClosed()});
            r.setAllowOrdersWhenClosed(req.allowOrdersWhenClosed());
        }

        if (!diff.isEmpty()) {
            restaurantRepository.save(r);
            auditService.record(restaurantId, actorUserId, "STAFF",
                    "RESTAURANT_PROFILE_UPDATED", "RESTAURANT", restaurantId,
                    renderDiff(diff));
        }
        return toDto(r);
    }

    @Transactional(readOnly = true)
    public PreviewResponse preview(Long restaurantId) {
        Restaurant r = load(restaurantId);
        List<String> notes = new ArrayList<>();
        if (!r.isPublished()) notes.add("unpublished");
        notes.add("menu empty (feature 04)");
        return new PreviewResponse(toDto(r), false, notes);
    }

    private Restaurant load(Long id) {
        return restaurantRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND,
                        HttpStatus.NOT_FOUND, "Restaurant not found"));
    }

    public RestaurantProfileResponse toDto(Restaurant r) {
        String logoUrl = r.getLogoStorageKey() == null ? null
                : storageService.url(r.getLogoStorageKey(), IMAGE_URL_TTL);
        String coverUrl = r.getCoverStorageKey() == null ? null
                : storageService.url(r.getCoverStorageKey(), IMAGE_URL_TTL);
        return new RestaurantProfileResponse(
                r.getPublicId(), r.getSlug(), r.getName(), r.getDescription(), r.getAddress(),
                r.getPhone(), r.getEmail(), r.getCurrency(), r.getLanguage(), r.getTimezone(),
                logoUrl, coverUrl,
                r.isServiceChargeEnabled(), r.getServiceChargeRate(),
                r.isTaxEnabled(), r.getTaxRate(), r.getTaxLabel(),
                r.getMaxPartiesPerTable(), r.isOrderingEnabled(), r.isAllowOrdersWhenClosed(),
                r.isPublished(), r.getPublishedAt(),
                r.getStatus().name(), r.getCreatedAt(), r.getUpdatedAt(), r.getVersion()
        );
    }

    private static BigDecimal scale2(BigDecimal v) {
        return v.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private static String abbreviate(String s) {
        if (s == null) return null;
        return s.length() <= 64 ? s : s.substring(0, 64) + "…";
    }

    /** Render the before/after map to a compact JSON object. Safe: no user-controlled keys. */
    private static String renderDiff(Map<String, Object[]> diff) {
        StringBuilder sb = new StringBuilder("{\"changed\":{");
        boolean first = true;
        for (Map.Entry<String, Object[]> e : diff.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(e.getKey()).append("\":{\"from\":")
                    .append(jsonValue(e.getValue()[0]))
                    .append(",\"to\":")
                    .append(jsonValue(e.getValue()[1]))
                    .append('}');
        }
        sb.append("}}");
        return sb.toString();
    }

    private static String jsonValue(Object v) {
        if (v == null) return "null";
        if (v instanceof Boolean || v instanceof Number) return v.toString();
        String s = v.toString().replace("\\", "\\\\").replace("\"", "\\\"");
        return "\"" + s + "\"";
    }

}
