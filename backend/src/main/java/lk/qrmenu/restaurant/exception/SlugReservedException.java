package lk.qrmenu.restaurant.exception;

import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import org.springframework.http.HttpStatus;

/** RE-09 AC3: slug collides with a platform-reserved word → 422. */
public class SlugReservedException extends AppException {
    public SlugReservedException(String slug) {
        super(ErrorCode.SLUG_RESERVED, HttpStatus.UNPROCESSABLE_ENTITY, "Slug is reserved: " + slug);
    }
}
