package com.gabriele.spotifyai.application.tool;

/**
 * An application-owned capability the LLM may request by name.
 *
 * <p>Implementations must treat arguments as untrusted and must never perform
 * arbitrary HTTP. Spotify HTTP stays in the Spotify adapter.
 */
public interface AiTool {

    String name();

    String description();

    Class<?> inputType();

    Object execute(Object arguments, AiToolExecutionContext context);
}
