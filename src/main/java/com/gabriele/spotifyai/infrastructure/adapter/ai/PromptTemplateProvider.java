package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import com.gabriele.spotifyai.shared.exception.AiServiceException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Provides versioned prompt templates for AI intent extraction.
 */
@FullApplicationOnly
@Component
public class PromptTemplateProvider {

    private static final String TEMPLATE_PATH = "prompts/intent-extraction-%s.txt";
    private static final String REFINEMENT_TEMPLATE_PATH = "prompts/intent-refinement-%s.txt";

    /**
     * Loads the intent extraction prompt template for the given version.
     */
    public String getIntentExtractionTemplate(String version) {
        return load(TEMPLATE_PATH.formatted(version));
    }

    /**
     * Loads the refinement prompt template for the given version.
     */
    public String getRefinementTemplate(String version) {
        return load(REFINEMENT_TEMPLATE_PATH.formatted(version));
    }

    /**
     * Renders a prompt template with the user's natural language input.
     */
    public String render(String template, String userPrompt) {
        String sanitized = userPrompt == null ? "" : userPrompt.replace("{{", "").replace("}}", "");
        return template.replace("{{prompt}}", sanitized);
    }

    private String load(String classpathLocation) {
        try {
            ClassPathResource resource = new ClassPathResource(classpathLocation);
            if (!resource.exists()) {
                throw new AiServiceException("Prompt template not found: " + classpathLocation);
            }
            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new AiServiceException("Failed to load prompt template: " + classpathLocation, ex);
        }
    }
}
