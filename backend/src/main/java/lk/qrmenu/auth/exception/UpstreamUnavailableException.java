package lk.qrmenu.auth.exception;

import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public class UpstreamUnavailableException extends AppException {
    public UpstreamUnavailableException(String detail) {
        super(ErrorCode.UPSTREAM_UNAVAILABLE, HttpStatus.SERVICE_UNAVAILABLE, detail);
    }
}
