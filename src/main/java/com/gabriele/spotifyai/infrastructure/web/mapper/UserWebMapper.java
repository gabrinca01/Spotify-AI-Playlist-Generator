package com.gabriele.spotifyai.infrastructure.web.mapper;

import com.gabriele.spotifyai.domain.user.AuthenticatedUser;
import com.gabriele.spotifyai.domain.user.SpotifyProfile;
import com.gabriele.spotifyai.infrastructure.web.dto.response.CurrentUserResponse;
import org.springframework.stereotype.Component;

/**
 * Maps domain user models to API response DTOs.
 */
@Component
public class UserWebMapper {

    /**
     * Maps an authenticated user to the current-user API response.
     *
     * @param user the authenticated user
     * @return API response DTO
     */
    public CurrentUserResponse toResponse(AuthenticatedUser user) {
        SpotifyProfile profile = user.profile();
        return CurrentUserResponse.builder()
                .id(user.userId() != null ? user.userId().value().value().toString() : null)
                .spotifyUserId(profile.spotifyUserId())
                .displayName(profile.displayName())
                .email(profile.email())
                .country(profile.country())
                .profileImageUrl(profile.profileImageUrl())
                .build();
    }
}
