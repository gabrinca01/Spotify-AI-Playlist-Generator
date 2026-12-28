package com.gabriele.spotifyai.evaluation.retrieval;

/**
 * One synthetic preference sentence and its manual relevance grade for a query.
 *
 * <p>Grade 0 is irrelevant. Grades 1, 2 and 3 are relevant, with 3 the closest match.
 * The explanation is the reason for that grade. It is not sent to an embedding provider.
 *
 * @param id stable label inside the dataset, not a database id
 * @param content synthetic preference text written for this evaluation
 * @param grade relevance from 0 to 3
 * @param explanation why this grade was assigned
 */
public record RetrievalEvalMemory(String id, String content, int grade, String explanation) {

    public boolean relevant() {
        return grade >= RetrievalMetrics.RELEVANT_AT_LEAST;
    }
}
