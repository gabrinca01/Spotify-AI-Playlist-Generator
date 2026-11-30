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
    private static final String TOOL_PLANNING_TEMPLATE_PATH = "prompts/tool-planning-%s.txt";
    private static final String CANDIDATE_SELECTION_TEMPLATE_PATH = "prompts/candidate-selection-%s.txt";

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
     * Loads the tool-planning prompt template for the given version.
     */
    public String getToolPlanningTemplate(String version) {
        return load(TOOL_PLANNING_TEMPLATE_PATH.formatted(version));
    }

    /**
     * Loads the candidate-selection prompt template for the given version.
     */
    public String getCandidateSelectionTemplate(String version) {
        return load(CANDIDATE_SELECTION_TEMPLATE_PATH.formatted(version));
    }

    /**
     * Renders a prompt template with the user's natural language input.
     */
    public String render(String template, String userPrompt) {
        String sanitized = sanitize(userPrompt);
        return template.replace("{{prompt}}", sanitized);
    }

    /**
     * Renders the planning template with user prompt and extracted intent JSON.
     */
    public String renderPlanning(String template, String userPrompt, String intentJson) {
        return template
                .replace("{{prompt}}", sanitize(userPrompt))
                .replace("{{intent}}", intentJson == null ? "{}" : intentJson);
    }

    /**
     * Renders the candidate-selection template.
     */
    public String renderCandidateSelection(
            String template,
            String userPrompt,
            String intentJson,
            String candidatesJson,
            int requestedTrackCount) {
        return template
                .replace("{{prompt}}", sanitize(userPrompt))
                .replace("{{intent}}", intentJson == null ? "{}" : intentJson)
                .replace("{{candidates}}", candidatesJson == null ? "[]" : candidatesJson)
                .replace("{{requestedTrackCount}}", String.valueOf(requestedTrackCount));
    }

    private static String sanitize(String userPrompt) {
        return userPrompt == null ? "" : userPrompt.replace("{{", "").replace("}}", "");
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
