package lk.qrmenu.auth.exception;

import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public class SlugTakenException extends AppException {
    public SlugTakenException() {
        super(ErrorCode.SLUG_TAKEN, HttpStatus.CONFLICT, "Restaurant URL slug is already taken");
    }
}
