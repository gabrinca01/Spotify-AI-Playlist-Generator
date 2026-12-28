package com.gabriele.spotifyai.application.search;

import com.gabriele.spotifyai.application.dto.tool.TrackSearchToolRequest;

import java.util.Objects;

/**
 * One catalog lookup in a {@link SearchPlan}.
 */
public record SearchPlanStep(
        String id,
        SearchDimension dimension,
        SearchStepRole role,
        TrackSearchToolRequest request) {

    public SearchPlanStep {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(dimension, "dimension");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(request, "request");
    }
}
