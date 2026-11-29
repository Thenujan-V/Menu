package lk.qrmenu.unit.restaurant;

import lk.qrmenu.restaurant.dto.OpeningHoursRequest;
import lk.qrmenu.restaurant.dto.OpeningHoursRequest.DayHours;
import lk.qrmenu.restaurant.exception.InvalidOpeningHoursException;
import lk.qrmenu.restaurant.service.OpeningHoursService;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Pure validation unit tests for RE-05 (AC5). */
class OpeningHoursValidationTest {

    private final OpeningHoursService svc = new OpeningHoursService(null, null);

    @Test
    void RE05_singleDaytimeRangeAccepted() {
        var req = new OpeningHoursRequest(List.of(
                new DayHours(1, LocalTime.of(9, 0), LocalTime.of(17, 0), false, false)));
        assertThat(svc.validate(req)).hasSize(1);
    }

    @Test
    void RE05_lunchAndDinnerSplitAccepted() {
        var req = new OpeningHoursRequest(List.of(
                new DayHours(1, LocalTime.of(11, 0), LocalTime.of(14, 0), false, false),
                new DayHours(1, LocalTime.of(18, 0), LocalTime.of(22, 0), false, false)));
        assertThat(svc.validate(req)).hasSize(2);
    }

    @Test
    void RE05_overlappingRangesRejected() {
        var req = new OpeningHoursRequest(List.of(
                new DayHours(1, LocalTime.of(10, 0), LocalTime.of(12, 0), false, false),
                new DayHours(1, LocalTime.of(11, 0), LocalTime.of(13, 0), false, false)));
        assertThatThrownBy(() -> svc.validate(req))
                .isInstanceOf(InvalidOpeningHoursException.class);
    }

    @Test
    void RE05_endBeforeStartWithoutCrossMidnightRejected() {
        var req = new OpeningHoursRequest(List.of(
                new DayHours(5, LocalTime.of(22, 0), LocalTime.of(2, 0), false, false)));
        assertThatThrownBy(() -> svc.validate(req))
                .isInstanceOf(InvalidOpeningHoursException.class);
    }

    @Test
    void RE05_crossMidnightRangeAccepted_whenExplicit() {
        var req = new OpeningHoursRequest(List.of(
                new DayHours(5, LocalTime.of(22, 0), LocalTime.of(2, 0), true, false)));
        assertThat(svc.validate(req)).hasSize(1);
    }

    @Test
    void RE05_crossMidnightRequiresInvertedTimes() {
        var req = new OpeningHoursRequest(List.of(
                new DayHours(5, LocalTime.of(10, 0), LocalTime.of(14, 0), true, false)));
        assertThatThrownBy(() -> svc.validate(req))
                .isInstanceOf(InvalidOpeningHoursException.class);
    }

    @Test
    void RE05_closedDayRejectsOtherEntries() {
        var req = new OpeningHoursRequest(List.of(
                new DayHours(2, null, null, false, true),
                new DayHours(2, LocalTime.of(9, 0), LocalTime.of(17, 0), false, false)));
        assertThatThrownBy(() -> svc.validate(req))
                .isInstanceOf(InvalidOpeningHoursException.class);
    }

    @Test
    void RE05_closedDayAccepted_alone() {
        var req = new OpeningHoursRequest(List.of(
                new DayHours(2, null, null, false, true)));
        assertThat(svc.validate(req)).hasSize(1);
    }

    @Test
    void RE05_equalTimesRejected() {
        var req = new OpeningHoursRequest(List.of(
                new DayHours(1, LocalTime.of(9, 0), LocalTime.of(9, 0), false, false)));
        assertThatThrownBy(() -> svc.validate(req))
                .isInstanceOf(InvalidOpeningHoursException.class);
    }

    @Test
    void RE05_crossMidnightOverlappingWithDaytimeDetected() {
        // Cross-midnight 22:00→02:00 overlaps 01:00→03:00 on the same day.
        var req = new OpeningHoursRequest(List.of(
                new DayHours(1, LocalTime.of(22, 0), LocalTime.of(2, 0), true, false),
                new DayHours(1, LocalTime.of(1, 0), LocalTime.of(3, 0), false, false)));
        assertThatThrownBy(() -> svc.validate(req))
                .isInstanceOf(InvalidOpeningHoursException.class);
    }

    @Test
    void RE05_invalidDayOfWeekRejected() {
        var req = new OpeningHoursRequest(List.of(
                new DayHours(8, LocalTime.of(9, 0), LocalTime.of(17, 0), false, false)));
        assertThatThrownBy(() -> svc.validate(req))
                .isInstanceOf(InvalidOpeningHoursException.class);
    }
}
