package com.gabriele.spotifyai.evaluation.retrieval;

/**
 * Runs one labelled case against a retrieval implementation.
 *
 * <p>The evaluation core does not know whether the subject uses real embeddings,
 * a database, or a scripted ranking. A semantic-quality run must supply a subject
 * that calls the real embedding provider. A scripted subject is only for testing
 * the metrics.
 */
public interface RetrievalEvalSubject {

    /**
     * @param evalCase corpus, query and labels
     * @param limit maximum ranked memories to return
     * @return labels in retrieval order and the query latency
     */
    RetrievalQueryResult retrieve(RetrievalEvalCase evalCase, int limit);
}
