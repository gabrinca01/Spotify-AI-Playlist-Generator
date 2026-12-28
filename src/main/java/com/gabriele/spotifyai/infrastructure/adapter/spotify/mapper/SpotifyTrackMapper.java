package com.gabriele.spotifyai.infrastructure.adapter.spotify.mapper;

import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.playlist.TrackId;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.dto.SpotifyTrackObject;
import org.springframework.stereotype.Component;

/**
 * Maps Spotify catalog track objects to domain {@link Track} snapshots.
 */
@Component
public class SpotifyTrackMapper {

    /**
     * Maps a Spotify track search hit to a domain track.
     *
     * @param spotifyTrack Spotify API track object
     * @return domain track snapshot
     */
    public Track toDomain(SpotifyTrackObject spotifyTrack) {
        String artist = spotifyTrack.artists() != null && !spotifyTrack.artists().isEmpty()
                ? spotifyTrack.artists().getFirst().name()
                : "Unknown";
        String album = spotifyTrack.album() != null ? spotifyTrack.album().name() : null;
        Integer releaseYear = parseReleaseYear(spotifyTrack.album());

        return Track.builder()
                .id(TrackId.fromSpotifyUri(spotifyTrack.uri()))
                .name(spotifyTrack.name())
                .artist(artist)
                .album(album)
                .durationMs(spotifyTrack.durationMs())
                .releaseYear(releaseYear)
                .explicit(spotifyTrack.explicit())
                .build();
    }

    private Integer parseReleaseYear(SpotifyTrackObject.SpotifyAlbumObject album) {
        if (album == null || album.releaseDate() == null || album.releaseDate().isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(album.releaseDate().substring(0, 4));
        } catch (NumberFormatException | IndexOutOfBoundsException ex) {
            return null;
        }
    }
}
