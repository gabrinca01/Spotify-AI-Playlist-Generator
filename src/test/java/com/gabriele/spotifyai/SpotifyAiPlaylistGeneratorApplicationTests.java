package com.gabriele.spotifyai;

import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.FeatureFlagsPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies the Spring application context starts with the test profile wiring
 * (no real Postgres, Spotify, or OpenAI/Groq).
 */
@SpringBootTest
@ActiveProfiles({"test", "oauth"})
class SpotifyAiPlaylistGeneratorApplicationTests {

    @Autowired
    private CurrentUserPort currentUserPort;

    @Autowired
    private UserRepositoryPort userRepositoryPort;

    @Autowired
    private FeatureFlagsPort featureFlagsPort;

    @Test
    void contextLoads() {
        assertThat(currentUserPort).isNotNull();
        assertThat(userRepositoryPort).isNotNull();
        assertThat(featureFlagsPort).isNotNull();
    }
}
