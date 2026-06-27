package com.gabriele.spotifyai.infrastructure.web.controller;

import com.gabriele.spotifyai.application.port.in.GetCurrentUserUseCase;
import com.gabriele.spotifyai.infrastructure.web.dto.response.CurrentUserResponse;
import com.gabriele.spotifyai.infrastructure.web.mapper.UserWebMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for authenticated user information.
 */
@Tag(name = "Users", description = "Authenticated Spotify user")
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@SecurityRequirement(name = "oauth2")
public class UserController {

    private final GetCurrentUserUseCase getCurrentUserUseCase;
    private final UserWebMapper userWebMapper;

    /**
     * Returns the authenticated Spotify user's profile.
     *
     * @return current user profile
     */
    @Operation(summary = "Get current user", description = "Returns the authenticated Spotify user profile")
    @ApiResponse(responseCode = "200", description = "Profile retrieved")
    @ApiResponse(responseCode = "401", description = "Not authenticated")
    @GetMapping("/me")
    public ResponseEntity<CurrentUserResponse> getCurrentUser() {
        var user = getCurrentUserUseCase.getCurrentUser();
        return ResponseEntity.ok(userWebMapper.toResponse(user));
    }
}
