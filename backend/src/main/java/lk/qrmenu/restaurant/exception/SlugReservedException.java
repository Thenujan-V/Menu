package lk.qrmenu.restaurant.exception;

import lk.qrmenu.shared.exception.AppException;
import org.springframework.http.HttpStatus;

/** RE-09 AC3: slug collides with a platform-reserved word → 422. */
public class SlugReservedException extends AppException {
    public static final String CODE = "SLUG_RESERVED";
    public SlugReservedException(String slug) {
        super(CODE, HttpStatus.UNPROCESSABLE_ENTITY, "Slug is reserved: " + slug);
    }
}
