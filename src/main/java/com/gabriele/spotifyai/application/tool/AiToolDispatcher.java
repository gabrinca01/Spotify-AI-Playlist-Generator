package com.gabriele.spotifyai.application.tool;

import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Validates and routes LLM tool calls to application-owned tools.
 *
 * <p>Unknown tools are rejected. Spotify HTTP is never invoked from this class.
 */
@Slf4j
@FullApplicationOnly
@Component
public class AiToolDispatcher {

    private final Map<String, AiTool> tools;

    public AiToolDispatcher(List<AiTool> tools) {
        this.tools = tools.stream().collect(Collectors.toUnmodifiableMap(AiTool::name, Function.identity()));
    }

    public Object dispatch(String toolName, Object arguments, AiToolExecutionContext context) {
        if (toolName == null || toolName.isBlank()) {
            throw new ValidationException("tool", "Tool name is required");
        }
        AiTool tool = tools.get(toolName);
        if (tool == null) {
            throw new ValidationException("tool", "Unknown tool: " + toolName);
        }
        context.beginToolCall(toolName);
        log.info(
                "Tool selected={}, iteration={}/{}, correlationId={}",
                toolName, context.iterations(), context.maxIterations(), context.correlationId());
        if (arguments != null && !tool.inputType().isInstance(arguments)) {
            throw new ValidationException(
                    "tool",
                    "Invalid arguments for '%s': expected %s".formatted(toolName, tool.inputType().getSimpleName()));
        }
        log.info("Tool execution started: name={}, correlationId={}", toolName, context.correlationId());
        long started = System.nanoTime();
        try {
            Object result = tool.execute(arguments, context);
            log.info(
                    "Tool execution succeeded: name={}, durationMs={}, correlationId={}",
                    toolName,
                    (System.nanoTime() - started) / 1_000_000,
                    context.correlationId());
            return result;
        } catch (RuntimeException ex) {
            log.warn(
                    "Tool execution failed: name={}, durationMs={}, correlationId={}, error={}",
                    toolName,
                    (System.nanoTime() - started) / 1_000_000,
                    context.correlationId(),
                    ex.getClass().getSimpleName());
            throw ex;
        }
    }
}
