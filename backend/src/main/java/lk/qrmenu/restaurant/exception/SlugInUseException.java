package lk.qrmenu.restaurant.exception;

import lk.qrmenu.shared.exception.AppException;
import org.springframework.http.HttpStatus;

/** RE-09 AC3: duplicate slug (current OR historical) → 409. */
public class SlugInUseException extends AppException {
    public static final String CODE = "SLUG_IN_USE";
    public SlugInUseException(String slug) {
        super(CODE, HttpStatus.CONFLICT, "Slug already in use: " + slug);
    }
}
