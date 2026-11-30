package com.gabriele.spotifyai.evaluation.model;

import java.util.List;

/**
 * Expected structured fields aligned with {@code PlaylistIntent}.
 *
 * <p>Null / empty means "do not grade this field" unless the case behavior says otherwise.
 * Lists are compared as sets of normalized strings unless {@code requireExactListOrder} is true.
 */
public record IntentFieldExpectation(
        String title,
        String description,
        List<String> genres,
        List<String> moods,
        List<String> artists,
        Integer yearStart,
        Integer yearEnd,
        Integer durationMinutes,
        Integer maxTracks,
        boolean requireExactListOrder) {

    public IntentFieldExpectation {
        genres = genres == null ? List.of() : List.copyOf(genres);
        moods = moods == null ? List.of() : List.copyOf(moods);
        artists = artists == null ? List.of() : List.copyOf(artists);
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private String title;
        private String description;
        private List<String> genres = List.of();
        private List<String> moods = List.of();
        private List<String> artists = List.of();
        private Integer yearStart;
        private Integer yearEnd;
        private Integer durationMinutes;
        private Integer maxTracks;
        private boolean requireExactListOrder;

        public Builder title(String title) {
            this.title = title;
            return this;
        }

        public Builder description(String description) {
            this.description = description;
            return this;
        }

        public Builder genres(List<String> genres) {
            this.genres = genres;
            return this;
        }

        public Builder moods(List<String> moods) {
            this.moods = moods;
            return this;
        }

        public Builder artists(List<String> artists) {
            this.artists = artists;
            return this;
        }

        public Builder yearStart(Integer yearStart) {
            this.yearStart = yearStart;
            return this;
        }

        public Builder yearEnd(Integer yearEnd) {
            this.yearEnd = yearEnd;
            return this;
        }

        public Builder durationMinutes(Integer durationMinutes) {
            this.durationMinutes = durationMinutes;
            return this;
        }

        public Builder maxTracks(Integer maxTracks) {
            this.maxTracks = maxTracks;
            return this;
        }

        public Builder requireExactListOrder(boolean requireExactListOrder) {
            this.requireExactListOrder = requireExactListOrder;
            return this;
        }

        public IntentFieldExpectation build() {
            return new IntentFieldExpectation(
                    title,
                    description,
                    genres,
                    moods,
                    artists,
                    yearStart,
                    yearEnd,
                    durationMinutes,
                    maxTracks,
                    requireExactListOrder);
        }
    }
}
