package lk.qrmenu.auth.exception;

import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public class RoleEscalationException extends AppException {
    public RoleEscalationException(String detail) {
        super(ErrorCode.ROLE_ESCALATION, HttpStatus.FORBIDDEN, detail);
    }
}
