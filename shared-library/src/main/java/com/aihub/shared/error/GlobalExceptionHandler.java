package com.aihub.shared.error;

import com.aihub.shared.security.HubHeaders;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Renders every uncaught exception as an RFC 9457 {@code application/problem+json}
 * body, so all services fail in an identical, parseable shape.
 *
 * <p>Deliberate split: {@link ApiException} is an expected outcome and is logged
 * at WARN without a stack trace; anything else is a bug, is logged at ERROR
 * with its stack trace, and is reported to the client as a generic
 * {@code internal_error} so internals never leak into a response.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final URI PROBLEM_BASE = URI.create("https://docs.ai-knowledge-hub.dev/errors/");

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ProblemDetail> handleApiException(ApiException ex, HttpServletRequest request) {
        log.warn("{} on {} {}: {}",
                ex.errorCode().code(), request.getMethod(), request.getRequestURI(), ex.getMessage());

        ProblemDetail body = problem(ex.errorCode(), ex.getMessage(), request);
        if (!ex.details().isEmpty()) {
            body.setProperty("details", new TreeMap<>(ex.details()));
        }
        return ResponseEntity.status(ex.errorCode().status()).body(body);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(MethodArgumentNotValidException ex,
                                                          HttpServletRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(error ->
                fieldErrors.putIfAbsent(error.getField(),
                        error.getDefaultMessage() == null ? "is invalid" : error.getDefaultMessage()));

        ProblemDetail body = problem(ErrorCode.VALIDATION_FAILED, "Request validation failed", request);
        body.setProperty("fieldErrors", fieldErrors);
        return ResponseEntity.status(ErrorCode.VALIDATION_FAILED.status()).body(body);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> handleUnreadable(HttpMessageNotReadableException ex,
                                                          HttpServletRequest request) {
        log.warn("Malformed request body on {} {}", request.getMethod(), request.getRequestURI());
        // The parser message can echo raw payload content, so it is not returned.
        ProblemDetail body = problem(ErrorCode.MALFORMED_REQUEST, "Request body could not be parsed", request);
        return ResponseEntity.status(ErrorCode.MALFORMED_REQUEST.status()).body(body);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception on {} {}", request.getMethod(), request.getRequestURI(), ex);

        ProblemDetail body = problem(ErrorCode.INTERNAL_ERROR,
                "An unexpected error occurred. Quote the correlationId when reporting this.", request);
        return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.status()).body(body);
    }

    private ProblemDetail problem(ErrorCode errorCode, String detail, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(errorCode.status(), detail);
        problem.setType(PROBLEM_BASE.resolve(errorCode.code()));
        problem.setTitle(errorCode.status().getReasonPhrase());
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", errorCode.code());
        problem.setProperty("timestamp", Instant.now().toString());

        String correlationId = request.getHeader(HubHeaders.CORRELATION_ID);
        if (correlationId != null && !correlationId.isBlank()) {
            problem.setProperty("correlationId", correlationId);
        }
        return problem;
    }
}
