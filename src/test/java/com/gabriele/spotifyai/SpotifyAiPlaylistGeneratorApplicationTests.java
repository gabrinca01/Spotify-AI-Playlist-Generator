package com.gabriele.spotifyai;

import com.gabriele.spotifyai.application.port.in.GetCurrentUserUseCase;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles({"test", "oauth"})
class SpotifyAiPlaylistGeneratorApplicationTests {

    @MockBean
    private GetCurrentUserUseCase getCurrentUserUseCase;

    @Test
    void contextLoads() {
    }
}
