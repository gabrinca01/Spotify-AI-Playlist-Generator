package com.gabriele.spotifyai.infrastructure.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI / Swagger documentation configuration.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI spotifyAiOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Spotify AI Playlist Generator API")
                        .description("Production-grade API for AI-powered Spotify playlist generation")
                        .version("v1")
                        .contact(new Contact()
                                .name("Gabriele")
                                .email("contact@example.com")))
                .addSecurityItem(new SecurityRequirement().addList("oauth2"))
                .components(new Components()
                        .addSecuritySchemes("oauth2", new SecurityScheme()
                                .type(SecurityScheme.Type.OAUTH2)
                                .description("Spotify OAuth2 authentication")));
    }
}
