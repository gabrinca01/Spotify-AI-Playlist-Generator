package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import org.springframework.stereotype.Component;

/**
 * Provides versioned prompt templates for AI intent extraction.
 *
 * <p>Prompt versioning strategy:
 * <ul>
 *   <li>Templates stored as classpath resources: {@code prompts/intent-extraction-v1.txt}</li>
 *   <li>Version tracked in {@code app.ai.prompt-version} configuration</li>
 *   <li>Changes to prompts require a new version file — never mutate in place</li>
 *   <li>Version included in audit logs for reproducibility</li>
 * </ul>
 *
 * <p>Prompt testing strategy:
 * <ul>
 *   <li>Unit tests validate template rendering with fixture inputs</li>
 *   <li>Contract tests verify structured output schema compliance</li>
 *   <li>Golden-file tests compare extracted intents against expected JSON</li>
 *   <li>Integration tests (optional) run against real API with recorded responses</li>
 * </ul>
 */
@FullApplicationOnly
@Component
public class PromptTemplateProvider {

    private static final String TEMPLATE_PATH = "prompts/intent-extraction-%s.txt";
    private static final String REFINEMENT_TEMPLATE_PATH = "prompts/intent-refinement-%s.txt";

    /**
     * Loads the intent extraction prompt template for the given version.
     *
     * @param version prompt version (e.g. "v1")
     * @return the prompt template string
     */
    public String getIntentExtractionTemplate(String version) {
        // TODO: load from classpath resource prompts/intent-extraction-{version}.txt
        return "";
    }

    /**
     * Loads the refinement prompt template for the given version.
     *
     * @param version prompt version
     * @return the refinement prompt template
     */
    public String getRefinementTemplate(String version) {
        // TODO: load from classpath resource prompts/intent-refinement-{version}.txt
        return "";
    }

    /**
     * Renders a prompt template with the user's natural language input.
     *
     * @param template the prompt template with {{prompt}} placeholder
     * @param userPrompt the user's request
     * @return rendered prompt ready for AI
     */
    public String render(String template, String userPrompt) {
        // TODO: replace {{prompt}} placeholder, sanitize input
        return template.replace("{{prompt}}", userPrompt);
    }
}
