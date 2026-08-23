package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract tests for Spotify ErrorObject parsing.
 */
@DisplayName("SpotifyApiErrorHandler")
class SpotifyApiErrorHandlerTest {

    private final SpotifyApiErrorHandler handler = new SpotifyApiErrorHandler(new ObjectMapper());

    @Test
    @DisplayName("shouldParseErrorMessageFromErrorObject")
    void shouldParseErrorMessageFromErrorObject() {
        var ex = handler.handle(
                org.springframework.http.HttpStatus.NOT_FOUND,
                """
                {"error":{"status":404,"message":"Invalid playlist Id"}}
                """);
        assertThat(ex.getHttpStatus()).isEqualTo(404);
        assertThat(ex.getSpotifyMessage()).isEqualTo("Invalid playlist Id");
    }
}
