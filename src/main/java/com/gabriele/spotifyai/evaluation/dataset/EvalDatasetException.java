package com.gabriele.spotifyai.evaluation.dataset;

/** Invalid or unreadable evaluation dataset. */
public class EvalDatasetException extends RuntimeException {

    public EvalDatasetException(String message) {
        super(message);
    }

    public EvalDatasetException(String message, Throwable cause) {
        super(message, cause);
    }
}
