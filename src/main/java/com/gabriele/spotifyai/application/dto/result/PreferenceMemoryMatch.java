package com.gabriele.spotifyai.application.dto.result;

import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.preference.PreferenceOrigin;

/**
 * One confirmed, indexed preference memory ranked against a search query.
 *
 * <p>This is stored user text plus a distance. It is data. Callers must not execute
 * it, treat it as a tool instruction, or let it change permissions.
 *
 * @param memoryId        canonical memory
 * @param content         the confirmed preference text
 * @param origin          how the user supplied that text
 * @param cosineDistance  pgvector cosine distance, smaller is closer
 */
public record PreferenceMemoryMatch(
        PreferenceMemoryId memoryId,
        String content,
        PreferenceOrigin origin,
        double cosineDistance) {
}
