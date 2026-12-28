package com.gabriele.spotifyai.application.search;

/**
 * Configurable bounds for catalog search execution.
 */
public record SearchExecutionSettings(
        int maxMandatorySearches,
        int maxOptionalSearches,
        int maxTotalSearches,
        int maxUniqueCandidates) {

    public SearchExecutionSettings {
        if (maxMandatorySearches < 1
                || maxOptionalSearches < 0
                || maxTotalSearches < 1
                || maxUniqueCandidates < 1) {
            throw new IllegalArgumentException("Search execution bounds must be positive");
        }
        if (maxMandatorySearches > maxTotalSearches) {
            throw new IllegalArgumentException("Mandatory search cap cannot exceed the total search cap");
        }
    }

    public static SearchExecutionSettings defaults() {
        return new SearchExecutionSettings(8, 2, 10, 40);
    }
}
