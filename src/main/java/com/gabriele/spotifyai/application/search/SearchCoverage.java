package com.gabriele.spotifyai.application.search;

/**
 * Snapshot of search execution versus candidate yield.
 *
 * <p>Search coverage, candidate coverage, and final constraint satisfaction
 * are separate checks. Attempting an Italian keyword search does not prove
 * that returned tracks are Italian.
 */
public record SearchCoverage(
        int plannedMandatorySearches,
        int executedMandatorySearches,
        int executedExpansionSearches,
        int uniqueCandidates,
        int filteredCandidates,
        int candidateTarget,
        boolean expansionExhausted) {

    public boolean mandatorySearchComplete() {
        return plannedMandatorySearches > 0
                && executedMandatorySearches >= plannedMandatorySearches;
    }

    public boolean candidateCoverageSufficient() {
        return filteredCandidates >= candidateTarget;
    }
}
