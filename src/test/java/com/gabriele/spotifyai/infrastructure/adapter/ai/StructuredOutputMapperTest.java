package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gabriele.spotifyai.shared.exception.AiServiceException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StructuredOutputMapperTest {

    private final StructuredOutputMapper mapper = new StructuredOutputMapper();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void mapsArtistsAndTrackCount() throws Exception {
        var json = objectMapper.readTree("""
                {
                  "title": "MJ Mix",
                  "artists": ["Michael Jackson", "Queen"],
                  "maxTracks": 8
                }
                """);

        var intent = mapper.mapToIntent(json);

        assertThat(intent.getTitle()).isEqualTo("MJ Mix");
        assertThat(intent.getArtists()).containsExactly("Michael Jackson", "Queen");
        assertThat(intent.getMaxTracks()).isEqualTo(8);
    }

    @Test
    void rejectsMissingSearchCriteria() throws Exception {
        var json = objectMapper.readTree("""
                { "title": "Empty Mix", "artists": [], "maxTracks": 5 }
                """);

        assertThatThrownBy(() -> mapper.mapToIntent(json))
                .isInstanceOf(AiServiceException.class)
                .hasMessageContaining("search criterion");
    }

    @Test
    void mapsGenreAndYearWithoutArtists() throws Exception {
        var json = objectMapper.readTree("""
                {
                  "title": "80s Rock",
                  "artists": [],
                  "genres": ["rock"],
                  "yearRange": { "start": 1980, "end": 1989 },
                  "maxTracks": 20
                }
                """);

        var intent = mapper.mapToIntent(json);

        assertThat(intent.getTitle()).isEqualTo("80s Rock");
        assertThat(intent.getGenres()).containsExactly("rock");
        assertThat(intent.getYearRange().startYear()).isEqualTo(1980);
        assertThat(intent.getYearRange().endYear()).isEqualTo(1989);
        assertThat(intent.getMaxTracks()).isEqualTo(20);
    }

    @Test
    void clampsMaxTracksAboveCap() throws Exception {
        var json = objectMapper.readTree("""
                {
                  "title": "Huge Mix",
                  "artists": ["Queen"],
                  "maxTracks": 99
                }
                """);

        var intent = mapper.mapToIntent(json);

        assertThat(intent.getMaxTracks()).isEqualTo(30);
    }

    @Test
    void mapsSchemaV2NestedIntent() throws Exception {
        var json = objectMapper.readTree("""
                {
                  "schemaVersion": 2,
                  "playlist": {
                    "title": "Melancholic Alternative",
                    "description": "Atmospheric alternative rock from the 90s"
                  },
                  "musicalIdentity": {
                    "genres": ["alternative rock"],
                    "artists": { "required": ["Radiohead"], "excluded": ["Nickelback"] },
                    "releasePeriod": { "from": 1990, "to": 1999 }
                  },
                  "mood": { "primary": ["melancholic", "atmospheric"], "energy": "moderate" },
                  "discovery": { "popularityPreference": "less_mainstream" },
                  "constraints": { "maxTracksPerArtist": 3, "explicitContent": "avoid" },
                  "sequencing": { "energyProgression": "gradually_increasing", "avoidConsecutiveSameArtist": true },
                  "size": { "maxTracks": 25, "exact": true },
                  "maxTracks": 25,
                  "exactTrackCount": true
                }
                """);

        var intent = mapper.mapToIntent(json);

        assertThat(intent.getTitle()).isEqualTo("Melancholic Alternative");
        assertThat(intent.getGenres()).containsExactly("alternative rock");
        assertThat(intent.getRequiredArtists()).containsExactly("Radiohead");
        assertThat(intent.getExcludedArtists()).containsExactly("Nickelback");
        assertThat(intent.getYearRange().startYear()).isEqualTo(1990);
        assertThat(intent.getMoods()).contains("melancholic", "atmospheric");
        assertThat(intent.getPopularityPreference()).isEqualTo("less_mainstream");
        assertThat(intent.getMaxTracksPerArtist()).isEqualTo(3);
        assertThat(intent.getAvoidExplicit()).isTrue();
        assertThat(intent.requiresExactTrackCount()).isTrue();
        assertThat(intent.getUnsupportedCriteria()).isNotEmpty();
    }

    @Test
    void rejectsUnknownEnergyValue() throws Exception {
        var json = objectMapper.readTree("""
                {
                  "title": "Bad Energy",
                  "genres": ["rock"],
                  "energy": "turbo",
                  "maxTracks": 10
                }
                """);

        assertThatThrownBy(() -> mapper.mapToIntent(json))
                .isInstanceOf(AiServiceException.class)
                .hasMessageContaining("Unknown intent value");
    }
}
