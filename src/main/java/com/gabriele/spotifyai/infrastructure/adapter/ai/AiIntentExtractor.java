package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.shared.exception.AiServiceException;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Extracts structured {@link PlaylistIntent} from AI model responses.
 *
 * <p>Why structured outputs over free-form text:
 * <ul>
 *   <li>Type safety — domain model validated at extraction boundary</li>
 *   <li>Predictability — Spotify search requires known fields (genre, year, duration)</li>
 *   <li>Testability — JSON schema can be validated in contract tests</li>
 *   <li>Versioning — schema changes are explicit and backward-compatible</li>
 *   <li>No parsing ambiguity — eliminates regex/NL parsing of AI prose</li>
 * </ul>
 */
@Slf4j
@FullApplicationOnly
@Component
@RequiredArgsConstructor
public class AiIntentExtractor {

    private final StructuredOutputMapper structuredOutputMapper;

    /**
     * Parses AI response JSON into a validated PlaylistIntent.
     *
     * @param aiResponseJson the raw AI response
     * @return structured playlist intent
     * @throws AiServiceException if parsing or validation fails
     */
    public PlaylistIntent extract(JsonNode aiResponseJson) {
        // TODO: validate JSON schema, delegate to structuredOutputMapper
        log.debug("Extracting intent from AI response");
        return structuredOutputMapper.mapToIntent(aiResponseJson);
    }
}
