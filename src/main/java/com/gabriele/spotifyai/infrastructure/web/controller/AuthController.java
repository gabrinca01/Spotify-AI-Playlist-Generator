package com.gabriele.spotifyai.infrastructure.web.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Authentication flow helper endpoints (not user profile — see {@link UserController}).
 */
@Tag(name = "Auth", description = "OAuth2 authentication helpers")
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    /**
     * OAuth2 login success redirect target after Spotify callback.
     *
     * @return success confirmation
     */
    @Operation(summary = "Login success", description = "Confirmation endpoint after successful Spotify OAuth login")
    @GetMapping("/success")
    public ResponseEntity<Map<String, String>> loginSuccess() {
        return ResponseEntity.ok(Map.of(
                "status", "authenticated",
                "message", "Login successful. Call GET /api/v1/users/me to retrieve your profile."));
    }
}
