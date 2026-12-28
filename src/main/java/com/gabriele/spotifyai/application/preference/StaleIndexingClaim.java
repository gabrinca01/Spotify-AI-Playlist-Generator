package com.gabriele.spotifyai.application.preference;

import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;

/**
 * A confirmed memory left in {@code PROCESSING} past the lease, without its text.
 *
 * @param id       memory to recover
 * @param attempts attempts already counted for the abandoned claim
 */
public record StaleIndexingClaim(PreferenceMemoryId id, int attempts) {
}
