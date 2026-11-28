package lk.qrmenu.auth.exception;

import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public class EmailTakenException extends AppException {
    public EmailTakenException() {
        super(ErrorCode.EMAIL_TAKEN, HttpStatus.CONFLICT, "Email already registered");
    }
}
