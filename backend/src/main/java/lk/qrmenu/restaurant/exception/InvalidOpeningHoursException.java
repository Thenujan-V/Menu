package lk.qrmenu.restaurant.exception;

import lk.qrmenu.shared.exception.AppException;
import org.springframework.http.HttpStatus;

/** RE-05 AC5: overlapping ranges, end-before-start without {@code crossesMidnight}, etc. */
public class InvalidOpeningHoursException extends AppException {
    public static final String CODE = "INVALID_OPENING_HOURS";
    public InvalidOpeningHoursException(String detail) {
        super(CODE, HttpStatus.UNPROCESSABLE_ENTITY, detail);
    }
}
