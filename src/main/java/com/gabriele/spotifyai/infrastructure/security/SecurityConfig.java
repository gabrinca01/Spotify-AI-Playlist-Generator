package com.gabriele.spotifyai.infrastructure.security;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;

/**
 * Spring Security configuration for Spotify OAuth2 login and the session-authenticated API.
 *
 * <h2>CSRF decision</h2>
 * <p>The browser authenticates API calls with the session cookie, so every state-changing
 * request (POST, PUT, PATCH, DELETE) must carry a CSRF token — including {@code /api/**} and
 * {@code /logout}. Safe methods (GET, HEAD, OPTIONS, TRACE) never need one.
 *
 * <p>Tokens use the cookie-to-header pattern: {@link CookieCsrfTokenRepository} stores the token in
 * a JavaScript-readable {@code XSRF-TOKEN} cookie and the frontend echoes it in the
 * {@code X-XSRF-TOKEN} header. {@link SpaCsrfTokenRequestHandler} accepts the raw cookie value
 * or a masked token from {@code GET /api/v1/csrf}. {@link CsrfCookieFilter} re-issues the cookie
 * after Spring Security clears it on login and logout.
 *
 * <h2>CORS</h2>
 * <p>{@code cors()} applies the MVC CORS mapping from {@code WebConfig} inside the security chain,
 * so preflight requests are answered before authentication. CORS limits which origins may read
 * responses; it does not replace CSRF protection.
 *
 * <h2>Session decision</h2>
 * <p>Sessions are {@link SessionCreationPolicy#IF_REQUIRED} — OAuth2 authorization code
 * exchange requires a session. OAuth credentials are persisted in PostgreSQL on login;
 * the session retains the Spring Security principal with the internal user ID.
 *
 * <p>TODO: add refresh-token rotation when token refresh is implemented.
 */
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    static final String CSRF_TOKEN_ENDPOINT = "/api/v1/csrf";

    private static final String[] PUBLIC_ENDPOINTS = {
            "/",
            "/index.html",
            "/assets/**",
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
    private final AuthenticationSuccessHandler authenticationSuccessHandler;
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
                        .csrfTokenRepository(csrfTokenRepository())
                        .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler()))
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC_ENDPOINTS).permitAll()
                        .requestMatchers(HttpMethod.GET, CSRF_TOKEN_ENDPOINT).permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(apiAuthenticationEntryPoint))
                .oauth2Login(oauth2 -> oauth2
                        .authorizationEndpoint(authorization -> authorization
                                .authorizationRequestRepository(oAuth2AuthorizationRequestRepository))
                        .successHandler(authenticationSuccessHandler)
                        .failureHandler(oAuth2LoginFailureHandler))
                .oauth2Client(Customizer.withDefaults());
        return http.build();
    }

    /**
     * {@code XSRF-TOKEN} cookie, readable by JavaScript (that is its purpose; it is not a
     * credential on its own). {@code Secure} follows the request scheme, so it is set
     * automatically behind HTTPS when forwarded headers are trusted.
     */
    private static CookieCsrfTokenRepository csrfTokenRepository() {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookiePath("/");
        repository.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));
        return repository;
    }
}
