package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.result.UserPlaylistSummary;
import com.gabriele.spotifyai.application.port.in.ListUserPlaylistsUseCase;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.SpotifyUserPlaylistService;
import com.gabriele.spotifyai.infrastructure.security.SpotifyOAuthService;
import com.gabriele.spotifyai.shared.exception.UnauthorizedException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Lists Spotify playlists for the authenticated user.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ListUserPlaylistsService implements ListUserPlaylistsUseCase {

    private final CurrentUserPort currentUserPort;
    private final UserRepositoryPort userRepositoryPort;
    private final SpotifyOAuthService spotifyOAuthService;
    private final SpotifyUserPlaylistService spotifyUserPlaylistService;

    @Override
    public List<UserPlaylistSummary> listCurrentUserPlaylists() {
        User user = userRepositoryPort.findById(currentUserPort.getCurrentUserId())
                .orElseThrow(() -> new UnauthorizedException("User not found — please log in again"));
        return spotifyUserPlaylistService.listCurrentUserPlaylists(
                spotifyOAuthService.ensureValidToken(user));
    }
}
