package com.gabriele.spotifyai.shared.exception;

/**
 * Thrown when a requested resource cannot be found.
 */
public class ResourceNotFoundException extends BusinessException {

    public ResourceNotFoundException(String resourceType, String resourceId) {
        super("RESOURCE_NOT_FOUND",
                "%s with id '%s' not found".formatted(resourceType, resourceId));
    }
}
