package com.gabriele.spotifyai.application.tool;

import com.gabriele.spotifyai.application.dto.tool.TrackSearchToolRequest;
import com.gabriele.spotifyai.application.search.SearchDimension;
import com.gabriele.spotifyai.application.search.SearchExecutionSettings;
import com.gabriele.spotifyai.application.search.SearchPlan;
import com.gabriele.spotifyai.application.search.SearchPlanStep;
import com.gabriele.spotifyai.application.search.SearchStepRole;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.TrackSearchCriteria;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Deterministic mapping from {@link PlaylistIntent} to an application-owned search plan.
 *
 * <p>Required artists, preferred artists, tracks, genres, languages, and broad
 * discovery dimensions become mandatory searches. Preferred artists are searched
 * without becoming composition requirements. Inferred artist names are never added.
 */
public final class PlaylistIntentSearchMapper {

    private PlaylistIntentSearchMapper() {}

    public static List<TrackSearchToolRequest> from(PlaylistIntent intent) {
        return plan(intent).mandatoryRequests();
    }

    public static SearchPlan plan(PlaylistIntent intent) {
        return plan(intent, SearchExecutionSettings.defaults());
    }

    public static SearchPlan plan(PlaylistIntent intent, SearchExecutionSettings settings) {
        SearchExecutionSettings bounds = settings == null ? SearchExecutionSettings.defaults() : settings;
        int perSearch = candidatesPerSearch(intent);
        Integer yearFrom = intent.getYearRange() == null ? null : intent.getYearRange().startYear();
        Integer yearTo = intent.getYearRange() == null ? null : intent.getYearRange().endYear();
        List<String> genres = intent.getGenres();
        String keywordContext = keywordQuery(intent);
        List<SearchPlanStep> mandatory = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        Set<String> searchedArtists = new LinkedHashSet<>();

        for (String track : intent.getRequiredTracks()) {
            add(mandatory, seen, SearchDimension.REQUIRED_TRACK, SearchStepRole.MANDATORY,
                    new TrackSearchToolRequest(null, track, null, null, null, yearFrom, yearTo, perSearch));
        }
        for (String artist : requiredArtists(intent)) {
            if (isExcludedArtist(intent, artist)) {
                continue;
            }
            searchedArtists.add(normalize(artist));
            add(mandatory, seen, SearchDimension.REQUIRED_ARTIST, SearchStepRole.MANDATORY,
                    new TrackSearchToolRequest(artist, null, null, null, null, yearFrom, yearTo, perSearch));
        }
        for (String artist : intent.getPreferredArtists()) {
            if (isExcludedArtist(intent, artist) || !searchedArtists.add(normalize(artist))) {
                continue;
            }
            add(mandatory, seen, SearchDimension.PREFERRED_ARTIST, SearchStepRole.MANDATORY,
                    new TrackSearchToolRequest(artist, null, null, null, null, yearFrom, yearTo, perSearch));
        }
        for (String track : intent.getInspirationTracks()) {
            add(mandatory, seen, SearchDimension.INSPIRATION_TRACK, SearchStepRole.MANDATORY,
                    new TrackSearchToolRequest(null, track, null, null, null, null, null, perSearch));
        }
        for (String album : intent.getAlbums()) {
            add(mandatory, seen, SearchDimension.ALBUM, SearchStepRole.MANDATORY,
                    new TrackSearchToolRequest(null, null, album, null, null, yearFrom, yearTo, perSearch));
        }
        for (String genre : genres) {
            add(mandatory, seen, SearchDimension.GENRE, SearchStepRole.MANDATORY,
                    new TrackSearchToolRequest(
                            null, null, null, genre, keywordContext, yearFrom, yearTo, discoveryLimit(intent)));
        }
        for (String language : intent.getLanguages()) {
            add(mandatory, seen, SearchDimension.LANGUAGE, SearchStepRole.MANDATORY,
                    new TrackSearchToolRequest(
                            null, null, null, null, languageQuery(language, intent), yearFrom, yearTo,
                            discoveryLimit(intent)));
        }
        if (mentionsInternational(intent)) {
            add(mandatory, seen, SearchDimension.INTERNATIONAL, SearchStepRole.MANDATORY,
                    new TrackSearchToolRequest(
                            null, null, null, null, internationalQuery(intent), yearFrom, yearTo,
                            discoveryLimit(intent)));
        }
        if (mandatory.isEmpty()) {
            String keywords = keywordContext;
            if (keywords != null || intent.getYearRange() != null) {
                add(mandatory, seen, SearchDimension.BROAD_DISCOVERY, SearchStepRole.MANDATORY,
                        new TrackSearchToolRequest(
                                null, null, null, null, keywords, yearFrom, yearTo, discoveryLimit(intent)));
            }
        }

        List<SearchPlanStep> expansion = new ArrayList<>();
        if (!mandatory.isEmpty() && keywordContext != null && intent.getLanguages().isEmpty()
                && !mentionsInternational(intent) && genres.isEmpty()) {
            add(expansion, seen, SearchDimension.BROAD_DISCOVERY, SearchStepRole.EXPANSION,
                    new TrackSearchToolRequest(
                            null, null, null, null, keywordContext, yearFrom, yearTo, discoveryLimit(intent)));
        } else if (!mandatory.isEmpty() && intent.getYearRange() != null && genres.isEmpty()
                && intent.getLanguages().isEmpty() && !mentionsInternational(intent)
                && keywordContext == null) {
            add(expansion, seen, SearchDimension.BROAD_DISCOVERY, SearchStepRole.EXPANSION,
                    new TrackSearchToolRequest(
                            null, null, null, null, null, yearFrom, yearTo, discoveryLimit(intent)));
        }

        return new SearchPlan(
                cap(mandatory, bounds.maxMandatorySearches()),
                cap(expansion, bounds.maxOptionalSearches()));
    }

    static int candidatesPerArtist(PlaylistIntent intent) {
        return candidatesPerSearch(intent);
    }

    static int candidatesPerSearch(PlaylistIntent intent) {
        int artistCount = Math.max(1, requiredArtists(intent).size() + intent.getPreferredArtists().size());
        int share = (int) Math.ceil((double) intent.getMaxTracks() / artistCount);
        return Math.min(TrackSearchCriteria.MAX_LIMIT, Math.max(share + 3, 10));
    }

    public static List<String> requiredArtists(PlaylistIntent intent) {
        LinkedHashSet<String> names = new LinkedHashSet<>();
        names.addAll(intent.getRequiredArtists());
        Set<String> preferred = normalizedSet(intent.getPreferredArtists());
        for (String artist : intent.getArtists()) {
            if (!preferred.contains(normalize(artist))) {
                names.add(artist);
            }
        }
        return List.copyOf(names);
    }

    private static int discoveryLimit(PlaylistIntent intent) {
        return Math.min(TrackSearchCriteria.MAX_LIMIT, Math.max(intent.getMaxTracks(), TrackSearchCriteria.DEFAULT_LIMIT));
    }

    private static String keywordQuery(PlaylistIntent intent) {
        List<String> parts = new ArrayList<>();
        parts.addAll(intent.getMoods());
        if (intent.getConcept() != null && !intent.getConcept().isBlank()) {
            parts.add(intent.getConcept());
        }
        if (intent.getOccasion() != null && !intent.getOccasion().isBlank()) {
            parts.add(intent.getOccasion());
        }
        if (parts.isEmpty()) {
            return null;
        }
        return String.join(" ", distinct(parts));
    }

    private static String languageQuery(String language, PlaylistIntent intent) {
        List<String> parts = new ArrayList<>();
        parts.add(language);
        String context = keywordQuery(intent);
        if (context != null) {
            parts.add(context);
        }
        return String.join(" ", distinct(parts));
    }

    private static String internationalQuery(PlaylistIntent intent) {
        List<String> parts = new ArrayList<>();
        String context = keywordQuery(intent);
        if (context != null) {
            parts.add(context);
        }
        parts.add("international");
        return String.join(" ", distinct(parts));
    }

    static boolean mentionsInternational(PlaylistIntent intent) {
        return containsInternational(intent.getOriginalPrompt())
                || containsInternational(intent.getConcept())
                || containsInternational(intent.getDescription())
                || containsInternational(intent.getTitle())
                || intent.getHardConstraints().stream().anyMatch(PlaylistIntentSearchMapper::containsInternational)
                || intent.getSoftPreferences().stream().anyMatch(PlaylistIntentSearchMapper::containsInternational);
    }

    private static boolean containsInternational(String value) {
        return value != null && value.toLowerCase(Locale.ROOT).contains("international");
    }

    private static boolean isExcludedArtist(PlaylistIntent intent, String artist) {
        String needle = normalize(artist);
        return intent.getExcludedArtists().stream().anyMatch(excluded -> normalize(excluded).equals(needle));
    }

    private static void add(
            List<SearchPlanStep> steps,
            Set<String> seen,
            SearchDimension dimension,
            SearchStepRole role,
            TrackSearchToolRequest request) {
        String key = String.join("|",
                nullToEmpty(request.artist()),
                nullToEmpty(request.track()),
                nullToEmpty(request.album()),
                nullToEmpty(request.genre()),
                nullToEmpty(request.keywords()),
                String.valueOf(request.yearFrom()),
                String.valueOf(request.yearTo()));
        if (seen.add(key)) {
            steps.add(new SearchPlanStep(dimension.name().toLowerCase(Locale.ROOT) + "-" + steps.size(),
                    dimension, role, request));
        }
    }

    private static List<SearchPlanStep> cap(List<SearchPlanStep> steps, int max) {
        if (steps.size() <= max) {
            return List.copyOf(steps);
        }
        return List.copyOf(steps.subList(0, max));
    }

    private static List<String> distinct(List<String> parts) {
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        List<String> result = new ArrayList<>();
        for (String part : parts) {
            if (part == null || part.isBlank()) {
                continue;
            }
            if (seen.add(part.trim().toLowerCase(Locale.ROOT))) {
                result.add(part.trim());
            }
        }
        return result;
    }

    private static Set<String> normalizedSet(List<String> values) {
        Set<String> normalized = new LinkedHashSet<>();
        for (String value : values) {
            normalized.add(normalize(value));
        }
        return normalized;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
