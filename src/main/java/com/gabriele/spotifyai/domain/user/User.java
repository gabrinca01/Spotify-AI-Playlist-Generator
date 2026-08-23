package com.gabriele.spotifyai.domain.user;

import lombok.Builder;
import lombok.Getter;

import java.time.Instant;
import java.util.Objects;

/**
 * User aggregate root representing an authenticated Spotify user.
 *
 * <p>Manages identity, Spotify profile linkage, and OAuth token lifecycle.
 * Business rules around token refresh belong here, not in infrastructure.
 */
@Getter
@Builder
public class User {

    private final UserId id;
    private final String spotifyUserId;
    private String displayName;
    private String email;
    private String country;
    private String profileImageUrl;
    private OAuthToken oauthToken;
    private final Instant createdAt;
    private Instant updatedAt;

    /**
     * Creates a new local user from a Spotify profile and OAuth credentials.
     *
     * @param profile Spotify profile data
     * @param token   OAuth credentials from the authorization server
     * @return a new {@link User} aggregate
     */
    public static User createNew(SpotifyProfile profile, OAuthToken token) {
        Objects.requireNonNull(profile, "Profile must not be null");
        Objects.requireNonNull(token, "Token must not be null");
        Instant now = Instant.now();
        return User.builder()
                .id(UserId.generate())
                .spotifyUserId(profile.spotifyUserId())
                .displayName(profile.displayName())
                .email(profile.email())
                .country(profile.country())
                .profileImageUrl(profile.profileImageUrl())
                .oauthToken(token)
                .createdAt(now)
                .updatedAt(now)
                .build();
    }

    /**
     * Synchronizes profile fields from the latest Spotify {@code /me} response.
     *
     * @param profile the current Spotify profile
     */
    public void syncFromSpotifyProfile(SpotifyProfile profile) {
        Objects.requireNonNull(profile, "Profile must not be null");
        if (!spotifyUserId.equals(profile.spotifyUserId())) {
            throw new IllegalArgumentException("Spotify profile user ID mismatch");
        }
        this.displayName = profile.displayName();
        this.email = profile.email();
        this.country = profile.country();
        this.profileImageUrl = profile.profileImageUrl();
        this.updatedAt = Instant.now();
    }

    /**
     * Updates the OAuth token after refresh or re-authentication.
     *
     * @param newToken the refreshed token
     */
    public void updateToken(OAuthToken newToken) {
        Objects.requireNonNull(newToken, "Token must not be null");
        this.oauthToken = newToken;
        this.updatedAt = Instant.now();
    }

    /**
     * Returns a valid access token, triggering refresh if expired.
     *
     * <p>Domain expresses the requirement; infrastructure performs the refresh.
     *
     * @return the current valid OAuth token
     * @throws IllegalStateException if token is expired and cannot be refreshed
     */
    public OAuthToken requireValidToken() {
        if (oauthToken == null) {
            throw new IllegalStateException("User has no OAuth token");
        }
        if (oauthToken.isExpired() && !oauthToken.canRefresh()) {
            throw new IllegalStateException("OAuth token expired and cannot be refreshed");
        }
        return oauthToken;
    }

    /**
     * Maps this aggregate to a {@link SpotifyProfile} value object.
     *
     * @return the profile snapshot
     */
    public SpotifyProfile toSpotifyProfile() {
        return SpotifyProfile.builder()
                .spotifyUserId(spotifyUserId)
                .displayName(displayName)
                .email(email)
                .country(country)
                .profileImageUrl(profileImageUrl)
                .build();
    }
}
