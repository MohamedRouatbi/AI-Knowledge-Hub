package com.aihub.shared.error;

import java.util.Map;

/**
 * Base class for every deliberately-thrown application error.
 *
 * <p>Anything extending this is considered an expected outcome and is rendered
 * by {@link GlobalExceptionHandler} without a stack trace. Anything that does
 * not extend it is treated as a bug and logged at ERROR with its stack trace.
 */
public class ApiException extends RuntimeException {

    private final ErrorCode errorCode;
    private final transient Map<String, Object> details;

    public ApiException(ErrorCode errorCode, String message) {
        this(errorCode, message, Map.of(), null);
    }

    public ApiException(ErrorCode errorCode, String message, Map<String, Object> details) {
        this(errorCode, message, details, null);
    }

    public ApiException(ErrorCode errorCode, String message, Map<String, Object> details, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
        this.details = details == null ? Map.of() : Map.copyOf(details);
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    /** Extra machine-readable context (field errors, ids, limits). Never null. */
    public Map<String, Object> details() {
        return details;
    }

    // --- Convenience factories for the cases we throw most often ---

    public static ApiException notFound(String resource, Object id) {
        return new ApiException(
                ErrorCode.RESOURCE_NOT_FOUND,
                "%s not found".formatted(resource),
                Map.of("resource", resource, "id", String.valueOf(id)));
    }

    public static ApiException conflict(String message, Map<String, Object> details) {
        return new ApiException(ErrorCode.RESOURCE_CONFLICT, message, details);
    }

    public static ApiException accessDenied(String message) {
        return new ApiException(ErrorCode.ACCESS_DENIED, message);
    }

    public static ApiException validation(String message, Map<String, Object> details) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, message, details);
    }
}
