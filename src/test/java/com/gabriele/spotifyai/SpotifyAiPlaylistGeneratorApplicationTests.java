package com.gabriele.spotifyai;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles({"test", "oauth"})
class SpotifyAiPlaylistGeneratorApplicationTests {

    @Test
    void contextLoads() {
    }
}
