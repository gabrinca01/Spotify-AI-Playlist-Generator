package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.result.UserPlaylistSummary;
import com.gabriele.spotifyai.application.port.in.ListUserPlaylistsUseCase;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.application.port.out.SpotifyCredentialsPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import com.gabriele.spotifyai.shared.exception.UnauthorizedException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Lists Spotify playlists for the authenticated user.
 *
 * <p>Spotify HTTP is not wrapped in a database transaction.
 */
@FullApplicationOnly
@Service
@RequiredArgsConstructor
public class ListUserPlaylistsService implements ListUserPlaylistsUseCase {

    private final CurrentUserPort currentUserPort;
    private final UserRepositoryPort userRepositoryPort;
    private final SpotifyCredentialsPort spotifyCredentialsPort;
    private final SpotifyClientPort spotifyClientPort;

    @Override
    public List<UserPlaylistSummary> listCurrentUserPlaylists() {
        User user = userRepositoryPort.findById(currentUserPort.getCurrentUserId())
                .orElseThrow(() -> new UnauthorizedException("User not found — please log in again"));
        return spotifyClientPort.listCurrentUserPlaylists(spotifyCredentialsPort.ensureValidToken(user));
    }
}
