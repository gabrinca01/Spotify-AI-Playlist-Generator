package com.gabriele.spotifyai.shared.exception;

/**
 * Thrown when AI service integration fails.
 *
 * <p>Covers OpenAI API errors, malformed structured outputs, and timeouts.
 */
public class AiServiceException extends BusinessException {

    public AiServiceException(String message) {
        super("AI_SERVICE_ERROR", message);
    }

    public AiServiceException(String message, Throwable cause) {
        super("AI_SERVICE_ERROR", message, cause);
    }
}
