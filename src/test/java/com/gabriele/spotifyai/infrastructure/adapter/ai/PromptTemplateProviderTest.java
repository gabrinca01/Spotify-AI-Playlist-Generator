package com.gabriele.spotifyai.infrastructure.adapter.ai;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PromptTemplateProviderTest {

    private final PromptTemplateProvider provider = new PromptTemplateProvider();

    @Test
    void loadsV1TemplateAndRendersPrompt() {
        String template = provider.getIntentExtractionTemplate("v1");
        String rendered = provider.render(template, "Create 5 tracks by Adele");

        assertThat(template).contains("{{prompt}}");
        assertThat(rendered).contains("Create 5 tracks by Adele");
        assertThat(rendered).doesNotContain("{{prompt}}");
    }
}
