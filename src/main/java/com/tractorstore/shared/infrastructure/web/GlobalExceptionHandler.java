package com.tractorstore.shared.infrastructure.web;

import com.tractorstore.shared.error.BusinessException;
import com.tractorstore.shared.error.ErrorKind;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * The only place where errors become HTTP responses (FR-014, research R8). Business errors keep
 * their own {@code code}: {@link ErrorKind#NOT_FOUND} is 404, {@link ErrorKind#CONFLICT} is 409 and
 * {@link ErrorKind#INVALID} is 400.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  @ExceptionHandler(BusinessException.class)
  ResponseEntity<ApiError> handleBusiness(BusinessException error) {
    HttpStatus status =
        switch (error.kind()) {
          case NOT_FOUND -> HttpStatus.NOT_FOUND;
          case CONFLICT -> HttpStatus.CONFLICT;
          case INVALID -> HttpStatus.BAD_REQUEST;
        };
    return body(status, error.code(), error.getMessage(), null);
  }

  /** {@code @Valid @RequestBody} with constraint violations. */
  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ApiError> handleInvalidBody(MethodArgumentNotValidException error) {
    Map<String, String> details = new LinkedHashMap<>();
    error
        .getBindingResult()
        .getFieldErrors()
        .forEach(field -> details.putIfAbsent(field.getField(), field.getDefaultMessage()));
    return validationError(details);
  }

  /** Constraints on {@code @PathVariable}/{@code @RequestParam} (Spring MVC method validation). */
  @ExceptionHandler(HandlerMethodValidationException.class)
  ResponseEntity<ApiError> handleInvalidParameters(HandlerMethodValidationException error) {
    Map<String, String> details = new LinkedHashMap<>();
    error
        .getParameterValidationResults()
        .forEach(
            result ->
                result
                    .getResolvableErrors()
                    .forEach(
                        violation ->
                            details.putIfAbsent(
                                result.getMethodParameter().getParameterName(),
                                violation.getDefaultMessage())));
    return validationError(details);
  }

  @ExceptionHandler({
    HttpMessageNotReadableException.class,
    MethodArgumentTypeMismatchException.class,
    MissingServletRequestParameterException.class
  })
  ResponseEntity<ApiError> handleMalformed(Exception error) {
    log.debug("Malformed request: {}", error.getMessage());
    return body(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "Malformed request", null);
  }

  @ExceptionHandler(NoResourceFoundException.class)
  ResponseEntity<ApiError> handleNoRoute(NoResourceFoundException error) {
    return body(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found", null);
  }

  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  ResponseEntity<ApiError> handleMethodNotAllowed(HttpRequestMethodNotSupportedException error) {
    return body(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "Method not allowed", null);
  }

  /**
   * Last resort. Spring MVC client errors without a handler of their own (406, 415…) keep their 4xx
   * status with the generic {@code MALFORMED_REQUEST} code and a warning without stacktrace; only
   * real failures become 500 (review 002 #1).
   */
  @ExceptionHandler(Exception.class)
  ResponseEntity<ApiError> handleUnexpected(Exception error) {
    if (error instanceof ErrorResponse response && response.getStatusCode().is4xxClientError()) {
      HttpStatusCode status = response.getStatusCode();
      log.warn("Client error {}: {}", status.value(), error.getClass().getSimpleName());
      return body(status, "MALFORMED_REQUEST", "Malformed request", null);
    }
    return unexpected(error);
  }

  private static ResponseEntity<ApiError> validationError(Map<String, String> details) {
    return body(
        HttpStatus.BAD_REQUEST,
        "VALIDATION_ERROR",
        "Request validation failed",
        details.isEmpty() ? null : details);
  }

  private static ResponseEntity<ApiError> unexpected(Exception error) {
    log.error("Unexpected error", error);
    return body(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Unexpected error", null);
  }

  private static ResponseEntity<ApiError> body(
      HttpStatusCode status, String code, String message, Map<String, String> details) {
    return ResponseEntity.status(status)
        .contentType(MediaType.APPLICATION_JSON)
        .body(new ApiError(code, message, details, MDC.get(TraceIdFilter.MDC_KEY)));
  }
}
