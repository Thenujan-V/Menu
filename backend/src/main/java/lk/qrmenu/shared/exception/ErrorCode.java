package lk.qrmenu.shared.exception;

/**
 * Stable machine-readable error codes. See docs/architecture.md section 3.10.
 * The catalog is intentionally string-typed so later phases can add codes without
 * breaking the compiled surface of this constants file.
 */
public final class ErrorCode {
    private ErrorCode() {}

    public static final String VALIDATION_FAILED       = "VALIDATION_FAILED";
    public static final String AUTH_REQUIRED           = "AUTH_REQUIRED";
    public static final String ROLE_INSUFFICIENT       = "ROLE_INSUFFICIENT";
    public static final String TENANT_MISMATCH         = "TENANT_MISMATCH";
    public static final String TENANT_NOT_RESOLVED     = "TENANT_NOT_RESOLVED";
    public static final String RESOURCE_NOT_FOUND      = "RESOURCE_NOT_FOUND";
    public static final String IDEMPOTENCY_KEY_REUSED  = "IDEMPOTENCY_KEY_REUSED";
    public static final String RATE_LIMIT_EXCEEDED     = "RATE_LIMIT_EXCEEDED";
    public static final String IMAGE_TOO_LARGE         = "IMAGE_TOO_LARGE";
    public static final String IMAGE_FORMAT_UNSUPPORTED = "IMAGE_FORMAT_UNSUPPORTED";
    public static final String UPSTREAM_UNAVAILABLE    = "UPSTREAM_UNAVAILABLE";
    public static final String STORAGE_KEY_INVALID     = "STORAGE_KEY_INVALID";
    public static final String INTERNAL_ERROR          = "INTERNAL_ERROR";
}
