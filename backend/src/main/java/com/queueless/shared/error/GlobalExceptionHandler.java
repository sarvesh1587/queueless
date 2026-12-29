package com.queueless.shared.error;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    public record FieldError(String field, String message) {
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> business(BusinessException ex) {
        ErrorCode code = ex.code();
        return ResponseEntity.status(code.status()).body(Problems.of(code, code.status(), ex.getMessage()));
    }

    /** A row lock was not free within the time limit, or PostgreSQL ended a deadlock. Nothing was changed. */
    @ExceptionHandler
    ResponseEntity<ProblemDetail> busy(PessimisticLockingFailureException ex) {
        return respond(ErrorCode.BUSY);
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> denied(AccessDeniedException ex) {
        return respond(ErrorCode.ACCESS_DENIED);
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> stale(OptimisticLockingFailureException ex) {
        return respond(ErrorCode.STALE_VERSION);
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> constraint(DataIntegrityViolationException ex) {
        // The driver's message quotes column values, which can be patient data, so only the constraint is logged.
        String constraint = Constraints.violated(ex);
        log.warn("Database constraint refused a write: {}", constraint);
        return respond(constraint.endsWith("_unique") ? ErrorCode.ALREADY_EXISTS : ErrorCode.CONFLICT);
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> unexpected(Exception ex) {
        log.error("Unhandled exception", ex);
        return respond(ErrorCode.INTERNAL_ERROR);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldError> fields = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldError(error.getField(), error.getDefaultMessage()))
                .toList();
        ProblemDetail problem = Problems.of(ErrorCode.VALIDATION_FAILED);
        problem.setProperty("fieldErrors", fields);
        return handleExceptionInternal(ex, problem, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return handleExceptionInternal(ex, Problems.of(ErrorCode.MALFORMED_REQUEST), headers, status, request);
    }

    /** Gives Spring MVC's own errors (wrong method, wrong media type and so on) the same shape. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Object problem = body;
        if (!(body instanceof ProblemDetail detail) || detail.getProperties() == null
                || !detail.getProperties().containsKey("code")) {
            if (status.is5xxServerError()) {
                log.error("Request failed", ex);
                problem = Problems.of(ErrorCode.INTERNAL_ERROR);
            } else if (status.isSameCodeAs(HttpStatus.NOT_FOUND)) {
                problem = Problems.of(ErrorCode.NOT_FOUND);
            } else {
                problem = Problems.of(ErrorCode.REQUEST_FAILED, status, ErrorCode.REQUEST_FAILED.defaultMessage());
            }
        }
        return super.handleExceptionInternal(ex, problem, headers, status, request);
    }

    private static ResponseEntity<ProblemDetail> respond(ErrorCode code) {
        return ResponseEntity.status(code.status()).body(Problems.of(code));
    }
}
