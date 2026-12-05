package lk.qrmenu.restaurant.exception;

import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import org.springframework.http.HttpStatus;

/** RE-05 AC5: overlapping ranges, end-before-start without {@code crossesMidnight}, etc. */
public class InvalidOpeningHoursException extends AppException {
    public InvalidOpeningHoursException(String detail) {
        super(ErrorCode.OPENING_HOURS_INVALID, HttpStatus.UNPROCESSABLE_ENTITY, detail);
    }
    public InvalidOpeningHoursException(String code, String detail) {
        super(code, HttpStatus.UNPROCESSABLE_ENTITY, detail);
    }
}
