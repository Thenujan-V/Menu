package lk.qrmenu.auth.exception;

import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public class RegistrationFailedException extends AppException {
    public RegistrationFailedException(String detail) {
        super(ErrorCode.REGISTRATION_FAILED, HttpStatus.INTERNAL_SERVER_ERROR, detail);
    }
}
