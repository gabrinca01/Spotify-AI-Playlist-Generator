package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.gabriele.spotifyai.infrastructure.config.properties.SpotifyProperties;
import com.gabriele.spotifyai.infrastructure.monitoring.ApplicationMetrics;
import com.gabriele.spotifyai.shared.exception.SpotifyApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Duration;

/**
 * Handles Spotify HTTP 429 responses per Web API rate-limit guidance.
 *
 * <p>On 429:
 * <ol>
 *   <li>Read {@code Retry-After} header (seconds)</li>
 *   <li>Wait {@code Retry-After + rate-limit-buffer-ms}</li>
 *   <li>Retry with exponential backoff up to {@code max-retries}</li>
 * </ol>
 *
 * <p>Never retries immediately or in tight loops.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SpotifyRateLimitInterceptor implements ClientHttpRequestInterceptor {

    private static final String RETRY_AFTER_HEADER = "Retry-After";

    private final SpotifyProperties spotifyProperties;
    private final ApplicationMetrics applicationMetrics;

    @Override
    public ClientHttpResponse intercept(
            HttpRequest request,
            byte[] body,
            ClientHttpRequestExecution execution) throws IOException {
        int attempt = 0;
        long backoffMs = spotifyProperties.getRetryBackoffMs();

        while (true) {
            ClientHttpResponse response = execution.execute(request, body);
            if (response.getStatusCode().value() != 429) {
                return response;
            }

            applicationMetrics.recordSpotifyRateLimit();
            attempt++;

            if (attempt > spotifyProperties.getMaxRetries()) {
                response.close();
                throw new SpotifyApiException(429,
                        "Spotify rate limit exceeded after " + spotifyProperties.getMaxRetries() + " retries");
            }

            long waitMs = resolveWaitMs(response, backoffMs);
            log.warn("Spotify 429 on {} — waiting {}ms before retry {}/{}",
                    request.getURI().getPath(), waitMs, attempt, spotifyProperties.getMaxRetries());
            response.close();
            sleep(waitMs);
            backoffMs = Math.min(backoffMs * 2, Duration.ofMinutes(1).toMillis());
        }
    }

    private long resolveWaitMs(ClientHttpResponse response, long fallbackBackoffMs) {
        String retryAfter = response.getHeaders().getFirst(RETRY_AFTER_HEADER);
        if (retryAfter != null) {
            try {
                long seconds = Long.parseLong(retryAfter.trim());
                return (seconds * 1000) + spotifyProperties.getRateLimitBufferMs();
            } catch (NumberFormatException e) {
                log.debug("Non-numeric Retry-After header: {}", retryAfter);
            }
        }
        return fallbackBackoffMs + spotifyProperties.getRateLimitBufferMs();
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SpotifyApiException(429, "Interrupted while waiting for Spotify rate limit", e);
        }
    }
}
