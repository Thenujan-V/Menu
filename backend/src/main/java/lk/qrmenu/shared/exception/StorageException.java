package lk.qrmenu.shared.exception;

import org.springframework.http.HttpStatus;

public class StorageException extends AppException {
    public StorageException(String detail, Throwable cause) {
        super(ErrorCode.UPSTREAM_UNAVAILABLE, HttpStatus.SERVICE_UNAVAILABLE, detail, cause);
    }
    public StorageException(String detail) {
        super(ErrorCode.UPSTREAM_UNAVAILABLE, HttpStatus.SERVICE_UNAVAILABLE, detail);
    }
}
