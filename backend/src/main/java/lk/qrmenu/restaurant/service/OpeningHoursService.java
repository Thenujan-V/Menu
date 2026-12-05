package lk.qrmenu.restaurant.service;

import lk.qrmenu.restaurant.dto.OpeningHoursRequest;
import lk.qrmenu.restaurant.dto.OpeningHoursResponse;
import lk.qrmenu.restaurant.exception.InvalidOpeningHoursException;
import lk.qrmenu.restaurant.repository.RestaurantOpeningHourRepository;
import lk.qrmenu.shared.model.RestaurantOpeningHour;
import lk.qrmenu.shared.service.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Opening-hours service (RE-05, AC5). Validation rules:
 * <ul>
 *   <li>At most one interval per day may have {@code closed=true}, and when closed, no other
 *       interval on that day is allowed.</li>
 *   <li>{@code opensAt} and {@code closesAt} must be non-null unless {@code closed=true}.</li>
 *   <li>If {@code closesAt > opensAt}: normal daytime range.</li>
 *   <li>If {@code closesAt <= opensAt}: cross-midnight range — must be explicit with
 *       {@code crossesMidnight=true}; a cross-midnight range with equal times is rejected.</li>
 *   <li>No two non-crossing intervals on the same day may overlap. Cross-midnight ranges
 *       overlap any other range that intersects either {@code [opens, 24:00)} or
 *       {@code [00:00, closes)} on the same day.</li>
 * </ul>
 *
 * <p>Replace-all semantics in one transaction (delete then insert), under the parent
 * restaurant's {@code @Version} check which the caller applies via save. Audited.
 */
@Service
public class OpeningHoursService {

    private final RestaurantOpeningHourRepository repo;
    private final AuditService auditService;

    public OpeningHoursService(RestaurantOpeningHourRepository repo, AuditService auditService) {
        this.repo = repo;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public OpeningHoursResponse get(Long restaurantId) {
        List<RestaurantOpeningHour> rows = repo.findAllByRestaurantIdOrderByDayOfWeekAscOpensAtAsc(restaurantId);
        List<OpeningHoursResponse.DayHours> out = new ArrayList<>(rows.size());
        for (RestaurantOpeningHour h : rows) {
            out.add(new OpeningHoursResponse.DayHours(
                    h.getDayOfWeek().getValue(),
                    h.getOpensAt(), h.getClosesAt(),
                    h.isCrossesMidnight(), h.isClosed()
            ));
        }
        return new OpeningHoursResponse(out);
    }

    @Transactional
    public OpeningHoursResponse replace(Long restaurantId, Long actorUserId, OpeningHoursRequest req) {
        List<Validated> validated = validate(req);

        repo.deleteAllByRestaurantId(restaurantId);
        for (Validated v : validated) {
            repo.save(RestaurantOpeningHour.create(restaurantId, v.day, v.opensAt, v.closesAt,
                    v.crossesMidnight, v.closed));
        }

        auditService.record(restaurantId, actorUserId, "STAFF",
                "RESTAURANT_HOURS_UPDATED", "RESTAURANT", restaurantId,
                "{\"intervalCount\":" + validated.size() + "}");

        return get(restaurantId);
    }

    /** Public for unit tests — pure validation, no DB side effect. */
    public List<Validated> validate(OpeningHoursRequest req) {
        if (req == null || req.hours() == null) {
            throw new InvalidOpeningHoursException("days[] is required");
        }

        Map<DayOfWeek, List<Validated>> byDay = new EnumMap<>(DayOfWeek.class);
        List<Validated> all = new ArrayList<>(req.hours().size());

        for (OpeningHoursRequest.DayHours d : req.hours()) {
            if (d == null || d.dayOfWeek() == null) {
                throw new InvalidOpeningHoursException("dayOfWeek is required");
            }
            if (d.dayOfWeek() < 1 || d.dayOfWeek() > 7) {
                throw new InvalidOpeningHoursException("dayOfWeek must be 1..7, got " + d.dayOfWeek());
            }
            DayOfWeek dow = DayOfWeek.of(d.dayOfWeek());
            boolean closed = Boolean.TRUE.equals(d.closed());

            LocalTime opens;
            LocalTime closes;
            boolean crosses = Boolean.TRUE.equals(d.crossesMidnight());

            if (closed) {
                // closed=true authoritatively means "no service this day". Any opensAt/closesAt
                // carried by the client is ignored (not rejected) — the DB stores the canonical
                // 00:00/00:00 sentinel. Still reject a nonsensical crosses=true on a closed day.
                if (crosses) {
                    throw new InvalidOpeningHoursException(
                            "closed=true cannot have crossesMidnight=true for day " + dow);
                }
                opens = LocalTime.MIDNIGHT;
                closes = LocalTime.MIDNIGHT;
            } else {
                if (d.opensAt() == null || d.closesAt() == null) {
                    throw new InvalidOpeningHoursException(
                            "opensAt and closesAt are required when closed=false for day " + dow);
                }
                opens = d.opensAt();
                closes = d.closesAt();
                int cmp = closes.compareTo(opens);
                if (cmp == 0) {
                    throw new InvalidOpeningHoursException(
                            "opensAt and closesAt must differ for day " + dow);
                }
                if (cmp < 0 && !crosses) {
                    throw new InvalidOpeningHoursException(
                            "closesAt <= opensAt requires crossesMidnight=true for day " + dow);
                }
                if (cmp > 0 && crosses) {
                    throw new InvalidOpeningHoursException(
                            "crossesMidnight=true requires closesAt <= opensAt for day " + dow);
                }
            }

            Validated v = new Validated(dow, opens, closes, crosses, closed);
            byDay.computeIfAbsent(dow, k -> new ArrayList<>()).add(v);
            all.add(v);
        }

        // Closed-day exclusivity + overlap checks per day.
        for (Map.Entry<DayOfWeek, List<Validated>> e : byDay.entrySet()) {
            List<Validated> rows = e.getValue();
            boolean anyClosed = rows.stream().anyMatch(r -> r.closed);
            if (anyClosed && rows.size() > 1) {
                throw new InvalidOpeningHoursException(
                        lk.qrmenu.shared.exception.ErrorCode.OPENING_HOURS_CLOSED_DAY_HAS_RANGES,
                        "closed=true must be the only entry for day " + e.getKey());
            }
            if (anyClosed) continue;

            // Sort by opens; detect overlap pairwise accounting for cross-midnight.
            rows.sort(Comparator.comparing((Validated r) -> r.opensAt).thenComparing(r -> r.closesAt));
            for (int i = 0; i < rows.size(); i++) {
                for (int j = i + 1; j < rows.size(); j++) {
                    if (overlaps(rows.get(i), rows.get(j))) {
                        throw new InvalidOpeningHoursException(
                                "overlapping intervals on day " + e.getKey());
                    }
                }
            }
        }

        return all;
    }

    /** Two same-day intervals overlap? Half-open semantics: [opens, closes). */
    private static boolean overlaps(Validated a, Validated b) {
        // Decompose each interval into one or two sub-intervals in a single 24h window.
        List<long[]> as = decompose(a);
        List<long[]> bs = decompose(b);
        for (long[] x : as) {
            for (long[] y : bs) {
                if (x[0] < y[1] && y[0] < x[1]) return true;
            }
        }
        return false;
    }

    /** Minutes-of-day ranges. Cross-midnight splits into [opens, 1440) and [0, closes). */
    private static List<long[]> decompose(Validated v) {
        long opens = v.opensAt.toSecondOfDay() / 60L;
        long closes = v.closesAt.toSecondOfDay() / 60L;
        if (!v.crossesMidnight) {
            return List.of(new long[]{opens, closes});
        }
        List<long[]> out = new ArrayList<>(2);
        if (opens < 1440) out.add(new long[]{opens, 1440});
        if (closes > 0) out.add(new long[]{0, closes});
        return out;
    }

    /** Immutable validated row. Public so unit tests can inspect. */
    public record Validated(DayOfWeek day, LocalTime opensAt, LocalTime closesAt,
                            boolean crossesMidnight, boolean closed) {}
}
