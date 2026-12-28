package com.gabriele.spotifyai.application.search;

import com.gabriele.spotifyai.application.dto.tool.TrackSearchToolRequest;

import java.util.List;

/**
 * Application-owned search plan derived from a normalized {@code PlaylistIntent}.
 */
public record SearchPlan(
        List<SearchPlanStep> mandatorySteps,
        List<SearchPlanStep> expansionSteps) {

    public SearchPlan {
        mandatorySteps = mandatorySteps == null ? List.of() : List.copyOf(mandatorySteps);
        expansionSteps = expansionSteps == null ? List.of() : List.copyOf(expansionSteps);
    }

    public List<TrackSearchToolRequest> mandatoryRequests() {
        return mandatorySteps.stream().map(SearchPlanStep::request).toList();
    }

    public boolean isEmpty() {
        return mandatorySteps.isEmpty() && expansionSteps.isEmpty();
    }
}
