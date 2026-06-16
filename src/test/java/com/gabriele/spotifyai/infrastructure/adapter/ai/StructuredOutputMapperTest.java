package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract tests for AI structured output mapping.
 *
 * <p>Uses golden-file JSON fixtures to verify schema compliance
 * without calling the real OpenAI API.
 */
@DisplayName("StructuredOutputMapper Contract")
class StructuredOutputMapperTest {

    private final StructuredOutputMapper mapper = new StructuredOutputMapper();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("shouldMapValidIntentJsonToDomainModel")
    void shouldMapValidIntentJsonToDomainModel() throws Exception {
        // TODO: load fixture from test/resources/fixtures/ai/intent-rock-80s.json
        String json = """
                {
                  "title": "Late 80s Rock",
                  "genres": ["rock"],
                  "yearRange": { "start": 1987, "end": 1989 },
                  "durationMinutes": 120,
                  "maxTracks": 50
                }
                """;
        var intent = mapper.mapToIntent(objectMapper.readTree(json));
        assertThat(intent.getTitle()).isEqualTo("Late 80s Rock");
    }

    @Test
    @DisplayName("shouldFailWhenRequiredFieldsAreMissing")
    void shouldFailWhenRequiredFieldsAreMissing() {
        // TODO: verify AiServiceException for malformed JSON
    }
}
