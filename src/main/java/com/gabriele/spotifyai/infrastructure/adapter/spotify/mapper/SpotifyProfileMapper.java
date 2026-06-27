package com.gabriele.spotifyai.infrastructure.adapter.spotify.mapper;

import com.gabriele.spotifyai.domain.user.SpotifyProfile;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.dto.SpotifyUserProfileResponse;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

/**
 * Maps Spotify API profile responses to domain {@link SpotifyProfile}.
 *
 * <p>Anti-corruption layer between Spotify JSON and domain model.
 */
@Component
public class SpotifyProfileMapper {

    /**
     * Maps a Spotify {@code /me} response to a domain profile.
     *
     * @param response the API response
     * @return domain profile
     */
    public SpotifyProfile toDomain(SpotifyUserProfileResponse response) {
        return SpotifyProfile.builder()
                .spotifyUserId(response.id())
                .displayName(response.displayName())
                .email(response.email())
                .country(response.country())
                .profileImageUrl(resolveProfileImageUrl(response.images()))
                .build();
    }

    private String resolveProfileImageUrl(List<SpotifyUserProfileResponse.SpotifyImageObject> images) {
        if (images == null || images.isEmpty()) {
            return null;
        }
        return images.stream()
                .filter(img -> img.url() != null)
                .max(Comparator.comparingInt(img -> img.height() != null ? img.height() : 0))
                .map(SpotifyUserProfileResponse.SpotifyImageObject::url)
                .orElse(null);
    }
}
