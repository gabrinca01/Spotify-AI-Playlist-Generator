package com.gabriele.spotifyai.domain.playlist;

import com.gabriele.spotifyai.domain.shared.DurationConstraint;
import com.gabriele.spotifyai.domain.shared.YearRange;
import lombok.Builder;
import lombok.Getter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Structured intent extracted from a natural language playlist request.
 *
 * <p>Represents the AI-parsed, validated business intent — not raw user text.
 * This is the contract between AI extraction and Spotify search logic.
 */
@Getter
@Builder
public class PlaylistIntent {

    private final String title;
    private final String description;
    private final List<String> genres;
    private final List<String> moods;
    private final List<String> artists;
    private final YearRange yearRange;
    private final DurationConstraint durationConstraint;
    private final int maxTracks;

    /**
     * Validates that the intent contains enough information for generation.
     *
     * @throws IllegalArgumentException if intent is insufficient
     */
    public void validate() {
        // TODO: enforce at least one search criterion (genre, artist, mood, or year)
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Playlist title is required");
        }
    }

    /**
     * Returns an unmodifiable view of genres.
     *
     * @return genre list
     */
    public List<String> getGenres() {
        return genres == null ? List.of() : Collections.unmodifiableList(genres);
    }

    /**
     * Merges a refinement intent into this intent for conversational updates.
     *
     * @param refinement the refinement intent from a follow-up prompt
     * @return a new merged {@link PlaylistIntent}
     */
    public PlaylistIntent merge(PlaylistIntent refinement) {
        Objects.requireNonNull(refinement, "Refinement must not be null");
        // TODO: implement merge strategy (refinement overrides, additive genres, etc.)
        return this;
    }
}
