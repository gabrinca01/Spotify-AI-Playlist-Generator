package com.gabriele.spotifyai.application.search;

/**
 * Distinguishes searches that must run from bounded Java expansion.
 */
public enum SearchStepRole {
    MANDATORY,
    EXPANSION
}
