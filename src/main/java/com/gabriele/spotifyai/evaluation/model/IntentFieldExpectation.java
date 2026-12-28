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
        boolean requireExactListOrder,
        List<String> requiredArtists,
        List<String> excludedArtists,
        List<String> requiredTracks,
        List<String> excludedTracks,
        List<String> inspirationTracks,
        Boolean exactTrackCount,
        Integer minTracks,
        Integer maxTracksPerArtist,
        Boolean avoidExplicit,
        Boolean clarificationNeeded,
        String popularityPreference,
        String energy,
        String energyProgression) {

    public IntentFieldExpectation {
        genres = genres == null ? List.of() : List.copyOf(genres);
        moods = moods == null ? List.of() : List.copyOf(moods);
        artists = artists == null ? List.of() : List.copyOf(artists);
        requiredArtists = requiredArtists == null ? List.of() : List.copyOf(requiredArtists);
        excludedArtists = excludedArtists == null ? List.of() : List.copyOf(excludedArtists);
        requiredTracks = requiredTracks == null ? List.of() : List.copyOf(requiredTracks);
        excludedTracks = excludedTracks == null ? List.of() : List.copyOf(excludedTracks);
        inspirationTracks = inspirationTracks == null ? List.of() : List.copyOf(inspirationTracks);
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
        private List<String> requiredArtists = List.of();
        private List<String> excludedArtists = List.of();
        private List<String> requiredTracks = List.of();
        private List<String> excludedTracks = List.of();
        private List<String> inspirationTracks = List.of();
        private Boolean exactTrackCount;
        private Integer minTracks;
        private Integer maxTracksPerArtist;
        private Boolean avoidExplicit;
        private Boolean clarificationNeeded;
        private String popularityPreference;
        private String energy;
        private String energyProgression;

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

        public Builder requiredArtists(List<String> requiredArtists) {
            this.requiredArtists = requiredArtists;
            return this;
        }

        public Builder excludedArtists(List<String> excludedArtists) {
            this.excludedArtists = excludedArtists;
            return this;
        }

        public Builder requiredTracks(List<String> requiredTracks) {
            this.requiredTracks = requiredTracks;
            return this;
        }

        public Builder excludedTracks(List<String> excludedTracks) {
            this.excludedTracks = excludedTracks;
            return this;
        }

        public Builder inspirationTracks(List<String> inspirationTracks) {
            this.inspirationTracks = inspirationTracks;
            return this;
        }

        public Builder exactTrackCount(Boolean exactTrackCount) {
            this.exactTrackCount = exactTrackCount;
            return this;
        }

        public Builder minTracks(Integer minTracks) {
            this.minTracks = minTracks;
            return this;
        }

        public Builder maxTracksPerArtist(Integer maxTracksPerArtist) {
            this.maxTracksPerArtist = maxTracksPerArtist;
            return this;
        }

        public Builder avoidExplicit(Boolean avoidExplicit) {
            this.avoidExplicit = avoidExplicit;
            return this;
        }

        public Builder clarificationNeeded(Boolean clarificationNeeded) {
            this.clarificationNeeded = clarificationNeeded;
            return this;
        }

        public Builder popularityPreference(String popularityPreference) {
            this.popularityPreference = popularityPreference;
            return this;
        }

        public Builder energy(String energy) {
            this.energy = energy;
            return this;
        }

        public Builder energyProgression(String energyProgression) {
            this.energyProgression = energyProgression;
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
                    requireExactListOrder,
                    requiredArtists,
                    excludedArtists,
                    requiredTracks,
                    excludedTracks,
                    inspirationTracks,
                    exactTrackCount,
                    minTracks,
                    maxTracksPerArtist,
                    avoidExplicit,
                    clarificationNeeded,
                    popularityPreference,
                    energy,
                    energyProgression);
        }
    }
}
