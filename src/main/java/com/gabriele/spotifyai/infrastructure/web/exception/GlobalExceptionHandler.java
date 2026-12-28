package com.gabriele.spotifyai.infrastructure.web.exception;

import com.gabriele.spotifyai.shared.exception.ConflictException;
import com.gabriele.spotifyai.shared.exception.IndexingUnavailableException;
import com.gabriele.spotifyai.shared.exception.RetrievalUnavailableException;
import com.gabriele.spotifyai.shared.exception.AiServiceException;
import com.gabriele.spotifyai.shared.exception.BusinessException;
import com.gabriele.spotifyai.shared.exception.ErrorResponse;
import com.gabriele.spotifyai.shared.exception.ResourceNotFoundException;
import com.gabriele.spotifyai.shared.exception.SpotifyApiException;
import com.gabriele.spotifyai.shared.exception.SpotifyIntegrationException;
import com.gabriele.spotifyai.shared.exception.AuthenticationFailedException;
import com.gabriele.spotifyai.shared.exception.CredentialPersistenceException;
import com.gabriele.spotifyai.shared.exception.DuplicateSpotifyUserException;
import com.gabriele.spotifyai.shared.exception.UnauthorizedException;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import com.gabriele.spotifyai.shared.logging.CorrelationIdHolder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Instant;
import java.util.List;

/**
 * Global exception handler mapping domain and application exceptions to HTTP responses.
 *
 * <p>Expected behavior:
 * <ul>
 *   <li>Business exceptions → appropriate 4xx with error code</li>
 *   <li>Validation errors → 400 with field-level details</li>
 *   <li>Integration errors → 502 with sanitized message</li>
 *   <li>Unexpected errors → 500 with generic message (no stack trace)</li>
 * </ul>
 *
 * <p>All responses include correlation ID for request tracing.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ValidationException.class)
    public ResponseEntity<ErrorResponse> handleValidation(ValidationException ex) {
        log.warn("Validation error: {}", ex.getMessage());
        return buildResponse(HttpStatus.BAD_REQUEST, ex);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleBeanValidation(MethodArgumentNotValidException ex) {
        List<ErrorResponse.FieldError> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> new ErrorResponse.FieldError(fe.getField(), fe.getDefaultMessage()))
                .toList();
        log.warn("Bean validation failed: {} field errors", fieldErrors.size());
        return ResponseEntity.badRequest().body(ErrorResponse.builder()
                .timestamp(Instant.now())
                .status(HttpStatus.BAD_REQUEST.value())
                .error(HttpStatus.BAD_REQUEST.getReasonPhrase())
                .errorCode("VALIDATION_ERROR")
                .message("Request validation failed")
                .correlationId(CorrelationIdHolder.get())
                .fieldErrors(fieldErrors)
                .build());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadableBody(HttpMessageNotReadableException ex) {
        log.warn("Unreadable request body");
        return ResponseEntity.badRequest().body(ErrorResponse.builder()
                .timestamp(Instant.now())
                .status(HttpStatus.BAD_REQUEST.value())
                .error(HttpStatus.BAD_REQUEST.getReasonPhrase())
                .errorCode("MALFORMED_REQUEST")
                .message("Request body is malformed or contains unsupported values")
                .correlationId(CorrelationIdHolder.get())
                .build());
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(ResourceNotFoundException ex) {
        log.warn("Resource not found: {}", ex.getMessage());
        return buildResponse(HttpStatus.NOT_FOUND, ex);
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ErrorResponse> handleConflict(ConflictException ex) {
        log.warn("Conflict: {}", ex.getMessage());
        return buildResponse(HttpStatus.CONFLICT, ex);
    }

    @ExceptionHandler(IndexingUnavailableException.class)
    public ResponseEntity<ErrorResponse> handleIndexingUnavailable(IndexingUnavailableException ex) {
        log.warn("Preference indexing unavailable");
        return buildResponse(HttpStatus.SERVICE_UNAVAILABLE, ex);
    }

    @ExceptionHandler(RetrievalUnavailableException.class)
    public ResponseEntity<ErrorResponse> handleRetrievalUnavailable(RetrievalUnavailableException ex) {
        log.warn("Preference retrieval unavailable");
        return buildResponse(HttpStatus.SERVICE_UNAVAILABLE, ex);
    }

    @ExceptionHandler(AuthenticationFailedException.class)
    public ResponseEntity<ErrorResponse> handleAuthenticationFailed(AuthenticationFailedException ex) {
        log.warn("Authentication failed: {}", ex.getMessage());
        return buildResponse(HttpStatus.UNAUTHORIZED, ex);
    }

    @ExceptionHandler(CredentialPersistenceException.class)
    public ResponseEntity<ErrorResponse> handleCredentialPersistence(CredentialPersistenceException ex) {
        log.error("Credential persistence failed: {}", ex.getMessage());
        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, ex);
    }

    @ExceptionHandler(DuplicateSpotifyUserException.class)
    public ResponseEntity<ErrorResponse> handleDuplicateSpotifyUser(DuplicateSpotifyUserException ex) {
        log.warn("Duplicate Spotify user: {}", ex.getMessage());
        return buildResponse(HttpStatus.CONFLICT, ex);
    }

    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<ErrorResponse> handleUnauthorized(UnauthorizedException ex) {
        log.warn("Unauthorized: {}", ex.getMessage());
        return buildResponse(HttpStatus.UNAUTHORIZED, ex);
    }

    @ExceptionHandler(SpotifyApiException.class)
    public ResponseEntity<ErrorResponse> handleSpotifyApi(SpotifyApiException ex) {
        HttpStatus status = mapSpotifyStatus(ex.getHttpStatus());
        if (ex.isReauthRequired()) {
            log.warn("Spotify re-auth required: {}", ex.getSpotifyMessage());
        } else {
            log.error("Spotify API error [{}]: {}", ex.getHttpStatus(), ex.getSpotifyMessage());
        }
        return ResponseEntity.status(status).body(ErrorResponse.builder()
                .timestamp(Instant.now())
                .status(status.value())
                .error(status.getReasonPhrase())
                .errorCode(ex.getErrorCode())
                .message(ex.getSpotifyMessage())
                .correlationId(CorrelationIdHolder.get())
                .build());
    }

    @ExceptionHandler(SpotifyIntegrationException.class)
    public ResponseEntity<ErrorResponse> handleSpotify(SpotifyIntegrationException ex) {
        log.error("Spotify integration error: {}", ex.getMessage(), ex);
        return buildResponse(HttpStatus.BAD_GATEWAY, ex);
    }

    private HttpStatus mapSpotifyStatus(int spotifyStatus) {
        return switch (spotifyStatus) {
            case 400 -> HttpStatus.BAD_REQUEST;
            case 401 -> HttpStatus.UNAUTHORIZED;
            case 403 -> HttpStatus.FORBIDDEN;
            case 404 -> HttpStatus.NOT_FOUND;
            case 429 -> HttpStatus.TOO_MANY_REQUESTS;
            default -> spotifyStatus >= 500 ? HttpStatus.BAD_GATEWAY : HttpStatus.UNPROCESSABLE_ENTITY;
        };
    }

    @ExceptionHandler(AiServiceException.class)
    public ResponseEntity<ErrorResponse> handleAi(AiServiceException ex) {
        log.error("AI service error: {}", ex.getMessage(), ex);
        return buildResponse(HttpStatus.BAD_GATEWAY, ex);
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusiness(BusinessException ex) {
        log.warn("Business error [{}]: {}", ex.getErrorCode(), ex.getMessage());
        return buildResponse(HttpStatus.UNPROCESSABLE_ENTITY, ex);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Void> handleNoResourceFound(NoResourceFoundException ex) {
        log.debug("Static resource not found: {}", ex.getResourcePath());
        return ResponseEntity.notFound().build();
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex) {
        log.error("Unexpected error", ex);
        return ResponseEntity.internalServerError().body(ErrorResponse.builder()
                .timestamp(Instant.now())
                .status(HttpStatus.INTERNAL_SERVER_ERROR.value())
                .error(HttpStatus.INTERNAL_SERVER_ERROR.getReasonPhrase())
                .errorCode("INTERNAL_ERROR")
                .message("An unexpected error occurred")
                .correlationId(CorrelationIdHolder.get())
                .build());
    }

    private ResponseEntity<ErrorResponse> buildResponse(HttpStatus status, BusinessException ex) {
        return ResponseEntity.status(status).body(ErrorResponse.builder()
                .timestamp(Instant.now())
                .status(status.value())
                .error(status.getReasonPhrase())
                .errorCode(ex.getErrorCode())
                .message(ex.getMessage())
                .correlationId(CorrelationIdHolder.get())
                .build());
    }
}
