package lk.qrmenu.restaurant.dto;

import java.time.LocalTime;
import java.util.List;

/** GET/PUT response for opening hours. Returns rows in (dayOfWeek, opensAt) order. */
public record OpeningHoursResponse(List<DayHours> hours) {
    public record DayHours(
            int dayOfWeek,
            LocalTime opensAt,
            LocalTime closesAt,
            boolean crossesMidnight,
            boolean closed
    ) {}
}
