package lk.qrmenu.restaurant.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.LocalTime;
import java.util.List;

/**
 * Replace-all payload for {@code PUT /api/restaurants/me/opening-hours} (RE-05, AC5).
 */
public record OpeningHoursRequest(
        @NotNull @Valid List<DayHours> hours
) {
    /** A single interval on one weekday. Multiple rows per weekday are allowed. */
    public record DayHours(
            @NotNull @Min(1) @Max(7) Integer dayOfWeek,     // ISO 1=Mon..7=Sun
            LocalTime opensAt,
            LocalTime closesAt,
            Boolean crossesMidnight,
            Boolean closed
    ) {}
}
