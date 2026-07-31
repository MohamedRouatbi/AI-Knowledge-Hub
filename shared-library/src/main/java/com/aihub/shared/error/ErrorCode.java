package com.aihub.shared.error;

import org.springframework.http.HttpStatus;

/**
 * Stable, machine-readable error identifiers returned to API clients.
 *
 * <p>The string {@link #code()} is part of the public API contract: the Angular
 * frontend and any external integrator may branch on it, so codes must never be
 * renamed once released. The HTTP status, by contrast, is an implementation
 * detail we are free to adjust.
 */
public enum ErrorCode {

    // --- 400 family ---
    VALIDATION_FAILED("validation_failed", HttpStatus.BAD_REQUEST),
    MALFORMED_REQUEST("malformed_request", HttpStatus.BAD_REQUEST),

    // --- 401 / 403 ---
    UNAUTHENTICATED("unauthenticated", HttpStatus.UNAUTHORIZED),
    INVALID_CREDENTIALS("invalid_credentials", HttpStatus.UNAUTHORIZED),
    TOKEN_EXPIRED("token_expired", HttpStatus.UNAUTHORIZED),
    ACCESS_DENIED("access_denied", HttpStatus.FORBIDDEN),
    TENANT_MISMATCH("tenant_mismatch", HttpStatus.FORBIDDEN),

    // --- 404 / 409 ---
    RESOURCE_NOT_FOUND("resource_not_found", HttpStatus.NOT_FOUND),
    RESOURCE_CONFLICT("resource_conflict", HttpStatus.CONFLICT),

    // --- 413 / 415 / 429 ---
    // RFC 9110 renamed 413; Spring deprecated PAYLOAD_TOO_LARGE for CONTENT_TOO_LARGE.
    // The public error code string stays "payload_too_large" — it is API contract.
    PAYLOAD_TOO_LARGE("payload_too_large", HttpStatus.CONTENT_TOO_LARGE),
    UNSUPPORTED_MEDIA_TYPE("unsupported_media_type", HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    RATE_LIMIT_EXCEEDED("rate_limit_exceeded", HttpStatus.TOO_MANY_REQUESTS),

    // --- 5xx ---
    INTERNAL_ERROR("internal_error", HttpStatus.INTERNAL_SERVER_ERROR),
    UPSTREAM_UNAVAILABLE("upstream_unavailable", HttpStatus.SERVICE_UNAVAILABLE);

    private final String code;
    private final HttpStatus status;

    ErrorCode(String code, HttpStatus status) {
        this.code = code;
        this.status = status;
    }

    public String code() {
        return code;
    }

    public HttpStatus status() {
        return status;
    }
}
