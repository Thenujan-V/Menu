package lk.qrmenu.restaurant.exception;

import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import org.springframework.http.HttpStatus;

/** RE-09 AC3: duplicate slug (current OR historical) → 409. */
public class SlugInUseException extends AppException {
    public SlugInUseException(String slug) {
        super(ErrorCode.SLUG_IN_USE, HttpStatus.CONFLICT, "Slug already in use: " + slug);
    }
}
