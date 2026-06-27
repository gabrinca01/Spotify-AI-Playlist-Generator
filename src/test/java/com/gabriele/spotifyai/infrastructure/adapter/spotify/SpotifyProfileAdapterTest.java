package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.gabriele.spotifyai.infrastructure.adapter.spotify.mapper.SpotifyProfileMapper;
import com.gabriele.spotifyai.shared.exception.UnauthorizedException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("SpotifyProfileAdapter")
class SpotifyProfileAdapterTest {

    @Mock
    private RestClient spotifyRestClient;

    @Mock
    private OAuth2AuthorizedClientService authorizedClientService;

    @Mock
    private SpotifyProfileMapper spotifyProfileMapper;

    @Mock
    private SpotifyApiErrorHandler spotifyApiErrorHandler;

    @InjectMocks
    private SpotifyProfileAdapter spotifyProfileAdapter;

    @Test
    @DisplayName("shouldFailWhenUserIsUnauthenticated")
    void shouldFailWhenUserIsUnauthenticated() {
        SecurityContextHolder.clearContext();

        assertThatThrownBy(() -> spotifyProfileAdapter.fetchCurrentUserProfile())
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    @DisplayName("shouldFailWhenSpotifyTokenIsMissing")
    void shouldFailWhenSpotifyTokenIsMissing() {
        var oauthUser = new DefaultOAuth2User(List.of(), Map.of("id", "user-1"), "id");
        var authentication = new OAuth2AuthenticationToken(oauthUser, oauthUser.getAuthorities(), "spotify");
        SecurityContextHolder.getContext().setAuthentication(authentication);
        when(authorizedClientService.loadAuthorizedClient(eq("spotify"), eq("user-1"))).thenReturn(null);

        assertThatThrownBy(() -> spotifyProfileAdapter.fetchCurrentUserProfile())
                .isInstanceOf(UnauthorizedException.class);
    }
}
