package com.gabriele.spotifyai.infrastructure.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Fails fast at startup when Spotify OAuth credentials are missing or still placeholders.
 *
 * <p>Spring Boot does not load {@code .env} without {@code spring-dotenv}.
 * Without valid credentials Spotify returns {@code client_id: Invalid} on authorize.
 */
@Slf4j
@Component
public class SpotifyOAuthCredentialsValidator implements ApplicationRunner {

    @Value("${spring.security.oauth2.client.registration.spotify.client-id:}")
    private String clientId;

    @Value("${spring.security.oauth2.client.registration.spotify.client-secret:}")
    private String clientSecret;

    @Override
    public void run(ApplicationArguments args) {
        if (isMissingOrPlaceholder(clientId)) {
            throw new IllegalStateException("""
                    SPOTIFY_CLIENT_ID is missing or invalid.
                    1. Copy .env.example to .env in the project root
                    2. Set SPOTIFY_CLIENT_ID and SPOTIFY_CLIENT_SECRET from the Spotify Developer Dashboard
                    3. Restart the application
                    Dashboard: https://developer.spotify.com/dashboard
                    """);
        }
        if (isMissingOrPlaceholder(clientSecret)) {
            throw new IllegalStateException("""
                    SPOTIFY_CLIENT_SECRET is missing or invalid.
                    Copy .env.example to .env and set your Spotify app Client Secret.
                    """);
        }
        log.info("Spotify OAuth credentials loaded (clientId suffix=...{})",
                clientId.length() > 4 ? clientId.substring(clientId.length() - 4) : "****");
    }

    private boolean isMissingOrPlaceholder(String value) {
        if (value == null || value.isBlank()) {
            return true;
        }
        String lower = value.toLowerCase();
        return lower.contains("your_") || lower.contains("placeholder") || lower.equals("changeme");
    }
}
