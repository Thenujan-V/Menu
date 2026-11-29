package lk.qrmenu.unit.restaurant;

import lk.qrmenu.restaurant.config.ReservedSlugs;
import lk.qrmenu.restaurant.exception.SlugReservedException;
import lk.qrmenu.restaurant.service.SlugService;
import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Pure unit tests for RE-09 slug normalisation + validation. */
class SlugServiceValidationTest {

    private final SlugService svc = new SlugService(null, null, new ReservedSlugs(), null);

    @Test
    void RE09_trimsWhitespace_butRejectsUppercase() {
        // Spec: strictly [a-z0-9-]{3,60}. Trim the input but do NOT silently lowercase —
        // uppercase surfaces as a 422 so clients fix their request rather than relying
        // on server-side normalisation. See RE09_slugRegexEnforced_uppercaseLetters IT.
        assertThat(svc.normaliseAndValidate("  my-spot  ")).isEqualTo("my-spot");
        assertThatThrownBy(() -> svc.normaliseAndValidate("My-Spot"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.VALIDATION_FAILED);
    }

    @Test
    void RE09_acceptsLowercaseAlphanumericDash3to60() {
        assertThat(svc.normaliseAndValidate("abc")).isEqualTo("abc");
        assertThat(svc.normaliseAndValidate("a".repeat(60))).hasSize(60);
        assertThat(svc.normaliseAndValidate("cafe-01")).isEqualTo("cafe-01");
    }

    @Test
    void RE09_rejectsTooShortSlug() {
        assertThatThrownBy(() -> svc.normaliseAndValidate("ab"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.VALIDATION_FAILED);
    }

    @Test
    void RE09_rejectsTooLongSlug() {
        assertThatThrownBy(() -> svc.normaliseAndValidate("a".repeat(61)))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.VALIDATION_FAILED);
    }

    @Test
    void RE09_rejectsForbiddenCharacters() {
        assertThatThrownBy(() -> svc.normaliseAndValidate("my_spot"))
                .isInstanceOf(AppException.class);
        assertThatThrownBy(() -> svc.normaliseAndValidate("my spot"))
                .isInstanceOf(AppException.class);
        assertThatThrownBy(() -> svc.normaliseAndValidate("cafe!"))
                .isInstanceOf(AppException.class);
    }

    @Test
    void RE09_reservedSlugRejected() {
        assertThatThrownBy(() -> svc.normaliseAndValidate("admin"))
                .isInstanceOf(SlugReservedException.class);
        assertThatThrownBy(() -> svc.normaliseAndValidate("actuator"))
                .isInstanceOf(SlugReservedException.class);
        // Uppercase reserved words now fail the regex (422) BEFORE the reserved check,
        // because we no longer lowercase. Both outcomes are acceptable spec-wise.
        assertThatThrownBy(() -> svc.normaliseAndValidate("API"))
                .isInstanceOf(AppException.class);
    }
}
