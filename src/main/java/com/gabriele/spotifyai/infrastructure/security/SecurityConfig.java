package com.gabriele.spotifyai.infrastructure.security;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Spring Security configuration for Spotify OAuth2 login (vertical slice).
 *
 * <h2>CSRF decision</h2>
 * <p>CSRF protection is <strong>enabled</strong> for the OAuth2 browser login flow
 * ({@code /login/oauth2/**}) as required by Spring Security. It is <strong>disabled</strong>
 * for {@code /api/**} because this slice uses session cookies only after browser login;
 * API GET endpoints are safe methods. When cookie-based API mutations are added, revisit
 * using CSRF tokens or stateless JWT.
 *
 * <h2>Session decision</h2>
 * <p>Sessions are {@link SessionCreationPolicy#IF_REQUIRED} — OAuth2 authorization code
 * exchange requires a session to store the authorized client. This is not a fully stateless
 * API for the auth slice; token storage in DB is intentionally omitted.
 *
 * <h2>CORS</h2>
 * <p>Configured in {@link com.gabriele.spotifyai.infrastructure.config.WebConfig} for SPA clients.
 *
 * <p>TODO: persist authorized clients when database layer is introduced.
 * TODO: add refresh-token rotation when token storage is implemented.
 */
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private static final String[] PUBLIC_ENDPOINTS = {
            "/",
            "/index.html",
            "/favicon.ico",
            "/error",
            "/actuator/health/**",
            "/actuator/info",
            "/swagger-ui/**",
            "/api-docs/**",
            "/v3/api-docs/**",
            "/oauth2/**",
            "/login/oauth2/**"
    };

    private final ApiAuthenticationEntryPoint apiAuthenticationEntryPoint;
    private final OAuth2LoginSuccessHandler oAuth2LoginSuccessHandler;
    private final OAuth2LoginFailureHandler oAuth2LoginFailureHandler;

    /**
     * Persists OAuth2 authorization requests (state + PKCE code verifier) in cookies
     * so the Spotify callback survives HTTP session loss between login and callback.
     */
    @Bean
    public CookieOAuth2AuthorizationRequestRepository oAuth2AuthorizationRequestRepository() {
        return new CookieOAuth2AuthorizationRequestRepository();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            CookieOAuth2AuthorizationRequestRepository oAuth2AuthorizationRequestRepository)
            throws Exception {
        http
                .csrf(csrf -> csrf
                        .ignoringRequestMatchers("/api/**"))
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC_ENDPOINTS).permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(apiAuthenticationEntryPoint))
                .oauth2Login(oauth2 -> oauth2
                        .authorizationEndpoint(authorization -> authorization
                                .authorizationRequestRepository(oAuth2AuthorizationRequestRepository))
                        .successHandler(oAuth2LoginSuccessHandler)
                        .failureHandler(oAuth2LoginFailureHandler))
                .oauth2Client(org.springframework.security.config.Customizer.withDefaults());
        return http.build();
    }
}
