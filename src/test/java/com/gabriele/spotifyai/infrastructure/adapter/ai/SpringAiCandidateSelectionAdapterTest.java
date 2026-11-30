package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gabriele.spotifyai.application.dto.result.AiTrackSelectionProposal;
import com.gabriele.spotifyai.application.dto.tool.CandidateTrackView;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.infrastructure.config.properties.AiProperties;
import com.gabriele.spotifyai.infrastructure.monitoring.ApplicationMetrics;
import com.gabriele.spotifyai.shared.exception.AiServiceException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(MockitoExtension.class)
@DisplayName("SpringAiCandidateSelectionAdapter")
class SpringAiCandidateSelectionAdapterTest {

    @Mock private ChatClient chatClient;
    @Mock private PromptTemplateProvider promptTemplateProvider;

    private SpringAiCandidateSelectionAdapter adapter;

    @BeforeEach
    void setUp() {
        AiProperties properties = new AiProperties();
        properties.setPromptVersion("v1");
        properties.setToolTimeoutSeconds(5);
        adapter = new SpringAiCandidateSelectionAdapter(
                chatClient,
                promptTemplateProvider,
                new ObjectMapper(),
                properties,
                new ApplicationMetrics(new SimpleMeterRegistry()));
    }

    @Test
    void shouldParseStructuredSelectionJson() {
        AiTrackSelectionProposal proposal = adapter.parseProposal("""
                {"selectedTrackIds":["4uLU6hMCjMI75M1A2tKUQC","spotify:track:7ouMYWpwJ422jRcDASZB7P"]}
                """);

        assertThat(proposal.selectedTrackIds()).containsExactly(
                "4uLU6hMCjMI75M1A2tKUQC",
                "spotify:track:7ouMYWpwJ422jRcDASZB7P");
    }

    @Test
    void shouldParseSelectionWrappedInCodeFence() {
        AiTrackSelectionProposal proposal = adapter.parseProposal("""
                ```json
                {"selectedTrackIds":["4uLU6hMCjMI75M1A2tKUQC"]}
                ```
                """);

        assertThat(proposal.selectedTrackIds()).containsExactly("4uLU6hMCjMI75M1A2tKUQC");
    }

    @Test
    void shouldRejectMalformedAiResponse() {
        assertThatThrownBy(() -> adapter.parseProposal("not-json"))
                .isInstanceOf(AiServiceException.class);
    }

    @Test
    void shouldReturnEmptyProposalWhenNoCandidates() {
        AiTrackSelectionProposal proposal = adapter.proposeSelection(
                "80s rock",
                PlaylistIntent.builder().title("Rock").genres(List.of("rock")).maxTracks(10).build(),
                List.of(),
                10,
                "corr");

        assertThat(proposal.selectedTrackIds()).isEmpty();
    }
}
