package com.gabriele.spotifyai.infrastructure.config;

import com.gabriele.spotifyai.infrastructure.config.properties.CorsProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC configuration including CORS policy.
 *
 * <p>CORS is configured for SPA frontends on explicitly listed origins. Credentials are enabled
 * so the browser sends the session and CSRF cookies; therefore wildcard origins are rejected at
 * startup. Spring Security applies this mapping via {@code cors()} so preflights are answered
 * before authentication.
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    static final String[] ALLOWED_METHODS = {"GET", "POST", "PUT", "DELETE", "OPTIONS"};
    static final String[] ALLOWED_HEADERS = {"Content-Type", "X-XSRF-TOKEN", "X-Correlation-Id"};

    private final CorsProperties corsProperties;

    public WebConfig(CorsProperties corsProperties) {
        this.corsProperties = corsProperties;
        if (corsProperties.getAllowedOrigins().stream().anyMatch(origin -> origin.contains("*"))) {
            throw new IllegalStateException(
                    "app.cors.allowed-origins must list explicit origins; wildcards are not allowed with credentials");
        }
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(corsProperties.getAllowedOrigins().toArray(new String[0]))
                .allowedMethods(ALLOWED_METHODS)
                .allowedHeaders(ALLOWED_HEADERS)
                .allowCredentials(true)
                .maxAge(3600);
    }
}
