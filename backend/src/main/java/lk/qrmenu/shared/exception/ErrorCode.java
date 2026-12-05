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

    // Phase 2: auth, registration, staff
    public static final String EMAIL_TAKEN             = "EMAIL_TAKEN";
    public static final String SLUG_TAKEN              = "SLUG_TAKEN";
    public static final String REGISTRATION_FAILED     = "REGISTRATION_FAILED";
    public static final String EMAIL_NOT_VERIFIED      = "EMAIL_NOT_VERIFIED";
    public static final String CONCURRENT_UPDATE       = "CONCURRENT_UPDATE";
    public static final String LAST_OWNER              = "LAST_OWNER";
    public static final String ROLE_ESCALATION         = "ROLE_ESCALATION";
    public static final String CUSTOMER_TOKEN_ON_STAFF = "CUSTOMER_TOKEN_ON_STAFF";

    // Phase 3: restaurant profile, slug, opening hours, publish
    public static final String SLUG_INVALID             = "SLUG_INVALID";
    public static final String SLUG_IN_USE              = "SLUG_IN_USE";
    public static final String SLUG_RESERVED            = "SLUG_RESERVED";
    public static final String OPENING_HOURS_INVALID    = "OPENING_HOURS_INVALID";
    public static final String OPENING_HOURS_CLOSED_DAY_HAS_RANGES = "OPENING_HOURS_CLOSED_DAY_HAS_RANGES";
    public static final String PUBLISH_REQUIREMENTS_NOT_MET = "PUBLISH_REQUIREMENTS_NOT_MET";
}
