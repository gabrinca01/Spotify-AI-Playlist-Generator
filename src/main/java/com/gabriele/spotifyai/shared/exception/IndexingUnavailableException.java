package com.gabriele.spotifyai.shared.exception;

/**
 * Preference indexing cannot accept work because no worker will process it.
 */
public class IndexingUnavailableException extends BusinessException {

    public IndexingUnavailableException() {
        super("INDEXING_UNAVAILABLE", "Preference indexing is not available");
    }
}
