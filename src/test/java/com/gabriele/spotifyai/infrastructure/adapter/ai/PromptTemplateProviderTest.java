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

    @Test
    void loadsToolPlanningTemplate() {
        String template = provider.getToolPlanningTemplate("v1");
        String rendered = provider.renderPlanning(template, "15 Radiohead songs from the 90s", "{\"artists\":[\"Radiohead\"]}");

        assertThat(template).contains("search_spotify_tracks");
        assertThat(template).contains("create_spotify_playlist");
        assertThat(template).contains("add_tracks_to_playlist");
        assertThat(rendered).contains("15 Radiohead songs from the 90s");
        assertThat(rendered).contains("Radiohead");
        assertThat(rendered).doesNotContain("{{prompt}}");
        assertThat(rendered).doesNotContain("{{intent}}");
    }

    @Test
    void loadsCandidateSelectionTemplate() {
        String template = provider.getCandidateSelectionTemplate("v1");
        String rendered = provider.renderCandidateSelection(
                template,
                "20 best 80s rock songs",
                "{\"genres\":[\"rock\"],\"maxTracks\":20}",
                "[{\"id\":\"spotify:track:abc\",\"name\":\"Song\"}]",
                20);

        assertThat(template).contains("selectedTrackIds");
        assertThat(rendered).contains("20 best 80s rock songs");
        assertThat(rendered).contains("spotify:track:abc");
        assertThat(rendered).contains("20");
        assertThat(rendered).doesNotContain("{{candidates}}");
        assertThat(rendered).doesNotContain("{{requestedTrackCount}}");
    }

    @Test
    void loadsV2Templates() {
        assertThat(provider.getIntentExtractionTemplate("v2")).contains("schemaVersion");
        assertThat(provider.getToolPlanningTemplate("v2")).contains("Hard constraints are mandatory");
        assertThat(provider.getCandidateSelectionTemplate("v2")).contains("exactTrackCount");
        assertThat(provider.getRefinementTemplate("v2")).contains("schemaVersion");
    }
}
