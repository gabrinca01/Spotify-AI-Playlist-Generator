package com.gabriele.spotifyai.evaluation.subject;

import com.gabriele.spotifyai.evaluation.model.EvalRunConfig;
import com.gabriele.spotifyai.evaluation.model.IntentExtractionOutcome;

/**
 * Port for the system under evaluation.
 *
 * <p>Offline tests supply a deterministic fake. Live eval supplies an adapter over
 * {@code AiClientPort}. Evaluation core never imports Spring AI.
 */
@FunctionalInterface
public interface IntentExtractionSubject {

    IntentExtractionOutcome extract(String prompt, EvalRunConfig config);
}
