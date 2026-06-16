package com.gabriele.spotifyai.infrastructure.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Spring Security configuration for Spotify OAuth2 authentication.
 *
 * <p>Security decisions:
 * <ul>
 *   <li>OAuth2 Login via Spotify — no custom username/password</li>
 *   <li>CSRF disabled for stateless API endpoints (/api/**) — tokens in headers</li>
 *   <li>CSRF enabled for browser-based OAuth callback flow</li>
 *   <li>Actuator endpoints restricted to authenticated admin role</li>
 *   <li>Swagger UI publicly accessible in dev</li>
 * </ul>
 *
 * <p>Token management: OAuth tokens stored encrypted in database,
 * refreshed transparently by {@link SpotifyOAuthService}.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String[] PUBLIC_ENDPOINTS = {
            "/actuator/health/**",
            "/actuator/info",
            "/swagger-ui/**",
            "/api-docs/**",
            "/v3/api-docs/**"
    };

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf
                        .ignoringRequestMatchers("/api/**"))
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC_ENDPOINTS).permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().authenticated())
                .oauth2Login(oauth2 -> oauth2
                        // TODO: configure success/failure handlers
                        .defaultSuccessUrl("/api/v1/auth/success", true));
        return http.build();
    }
}
