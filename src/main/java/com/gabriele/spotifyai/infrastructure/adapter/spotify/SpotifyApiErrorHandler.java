package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.dto.SpotifyErrorResponse;
import com.gabriele.spotifyai.shared.exception.SpotifyApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientResponseException;

import java.util.Optional;

/**
 * Parses Spotify HTTP error responses per OpenAPI {@code ErrorObject} schema.
 *
 * <p>Reads {@code error.message} for meaningful user feedback.
 * Never logs full response bodies if they may contain sensitive data.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SpotifyApiErrorHandler {

    private final ObjectMapper objectMapper;

    /**
     * Converts a RestClient error into a {@link SpotifyApiException}.
     *
     * @param ex the HTTP client exception
     * @return typed Spotify API exception
     */
    public SpotifyApiException handle(RestClientResponseException ex) {
        int status = ex.getStatusCode().value();
        String message = parseErrorMessage(ex).orElse(ex.getStatusText());
        log.warn("Spotify API error: status={}, message={}", status, message);
        return new SpotifyApiException(status, message, ex);
    }

    /**
     * Converts a status code and raw body into a {@link SpotifyApiException}.
     */
    public SpotifyApiException handle(HttpStatusCode statusCode, String responseBody) {
        int status = statusCode.value();
        String message = parseErrorMessage(responseBody).orElse(statusCode.toString());
        return new SpotifyApiException(status, message);
    }

    private Optional<String> parseErrorMessage(RestClientResponseException ex) {
        return parseErrorMessage(ex.getResponseBodyAsString());
    }

    private Optional<String> parseErrorMessage(String body) {
        if (body == null || body.isBlank()) {
            return Optional.empty();
        }
        try {
            SpotifyErrorResponse errorResponse = objectMapper.readValue(body, SpotifyErrorResponse.class);
            if (errorResponse.error() != null && errorResponse.error().message() != null) {
                return Optional.of(errorResponse.error().message());
            }
        } catch (Exception e) {
            log.debug("Could not parse Spotify error body as ErrorObject");
        }
        return Optional.empty();
    }
}
