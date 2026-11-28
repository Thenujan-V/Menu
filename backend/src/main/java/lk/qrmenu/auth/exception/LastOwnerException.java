package lk.qrmenu.auth.exception;

import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public class LastOwnerException extends AppException {
    public LastOwnerException() {
        super(ErrorCode.LAST_OWNER, HttpStatus.CONFLICT,
                "Cannot deactivate or demote the last active OWNER of a restaurant");
    }
}
