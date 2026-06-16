package com.gabriele.spotifyai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point for the Spotify AI Playlist Generator application.
 *
 * <p>Bootstraps Spring Boot with configuration properties scanning enabled
 * for type-safe externalized configuration across all bounded contexts.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class SpotifyAiPlaylistGeneratorApplication {

    /**
     * Starts the application context.
     *
     * @param args command-line arguments
     */
    public static void main(String[] args) {
        SpringApplication.run(SpotifyAiPlaylistGeneratorApplication.class, args);
    }
}
