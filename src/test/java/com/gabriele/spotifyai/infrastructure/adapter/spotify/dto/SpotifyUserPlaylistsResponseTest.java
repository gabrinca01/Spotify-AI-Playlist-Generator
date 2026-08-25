package com.gabriele.spotifyai.infrastructure.adapter.spotify.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SpotifyUserPlaylistsResponseTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void prefersItemsTotalOverDeprecatedTracks() throws Exception {
        String json = """
                {
                  "items": [
                    {
                      "id": "abc",
                      "name": "First",
                      "external_urls": { "spotify": "https://open.spotify.com/playlist/abc" },
                      "items": { "href": "https://api.spotify.com/v1/playlists/abc/items", "total": 7 },
                      "tracks": { "href": "https://api.spotify.com/v1/playlists/abc/tracks", "total": 0 }
                    }
                  ]
                }
                """;

        SpotifyUserPlaylistsResponse response = objectMapper.readValue(json, SpotifyUserPlaylistsResponse.class);

        assertThat(response.items()).hasSize(1);
        assertThat(response.items().getFirst().resolveTrackCount()).isEqualTo(7);
    }

    @Test
    void fallsBackToTracksWhenItemsMissing() throws Exception {
        String json = """
                {
                  "items": [
                    {
                      "id": "abc",
                      "name": "First",
                      "tracks": { "href": "https://api.spotify.com/v1/playlists/abc/tracks", "total": 4 }
                    }
                  ]
                }
                """;

        SpotifyUserPlaylistsResponse response = objectMapper.readValue(json, SpotifyUserPlaylistsResponse.class);

        assertThat(response.items().getFirst().resolveTrackCount()).isEqualTo(4);
    }
}
