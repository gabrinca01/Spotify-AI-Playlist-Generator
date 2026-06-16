package com.gabriele.spotifyai.infrastructure.web.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * REST controller for authentication-related endpoints.
 */
@Tag(name = "Auth", description = "Authentication endpoints")
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    /**
     * Returns the authenticated user's profile after OAuth2 login success.
     *
     * @param principal the OAuth2 authenticated user
     * @return user profile summary
     */
    @Operation(summary = "Get current user", description = "Returns authenticated user profile")
    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> getCurrentUser(
            @AuthenticationPrincipal OAuth2User principal) {
        // TODO: map to proper UserProfileResponse DTO
        if (principal == null) {
            return ResponseEntity.status(401).build();
        }
        return ResponseEntity.ok(Map.of(
                "spotifyUserId", principal.getName(),
                "displayName", principal.getAttribute("display_name")));
    }

    /**
     * OAuth2 login success redirect target.
     *
     * @return success confirmation
     */
    @GetMapping("/success")
    public ResponseEntity<Map<String, String>> loginSuccess() {
        return ResponseEntity.ok(Map.of("status", "authenticated"));
    }
}
