package com.gabriele.spotifyai.infrastructure.evaluation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.evaluation.dataset.EvalDatasetLoader;
import com.gabriele.spotifyai.evaluation.grader.GraderRegistry;
import com.gabriele.spotifyai.evaluation.model.EvalDataset;
import com.gabriele.spotifyai.evaluation.model.EvalRunConfig;
import com.gabriele.spotifyai.evaluation.model.EvalRunReport;
import com.gabriele.spotifyai.evaluation.model.IntentExtractionOutcome;
import com.gabriele.spotifyai.evaluation.model.UsageMetrics;
import com.gabriele.spotifyai.evaluation.report.JsonEvalReportWriter;
import com.gabriele.spotifyai.evaluation.report.MarkdownEvalReportWriter;
import com.gabriele.spotifyai.evaluation.runner.IntentExtractionEvalRunner;
import com.gabriele.spotifyai.evaluation.subject.IntentExtractionSubject;
import com.gabriele.spotifyai.infrastructure.adapter.ai.AiIntentExtractor;
import com.gabriele.spotifyai.infrastructure.adapter.ai.PromptTemplateProvider;
import com.gabriele.spotifyai.infrastructure.adapter.ai.StructuredOutputMapper;
import com.gabriele.spotifyai.shared.exception.AiServiceException;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Explicit live evaluation entry point (paid AI calls).
 *
 * <p>Does <strong>not</strong> call Spotify. Does <strong>not</strong> run during {@code mvn test}.
 *
 * <pre>
 *   mvn -Plive-eval exec:java
 * </pre>
 *
 * <p>Requires {@code OPENAI_API_KEY}. Optional: {@code OPENAI_BASE_URL}, {@code OPENAI_MODEL},
 * {@code EVAL_REPETITIONS}, {@code EVAL_PROMPT_VERSION}.
 */
public final class LiveIntentEvalCli {

    private LiveIntentEvalCli() {
    }

    public static void main(String[] args) throws Exception {
        String apiKey = env("OPENAI_API_KEY", null);
        if (apiKey == null || apiKey.isBlank()) {
            System.err.println("OPENAI_API_KEY is required for live evaluation.");
            System.exit(2);
            return;
        }

        String baseUrl = env("OPENAI_BASE_URL", "https://api.groq.com/openai");
        String model = env("OPENAI_MODEL", "openai/gpt-oss-20b");
        String promptVersion = env("EVAL_PROMPT_VERSION", "v2");
        int repetitions = Integer.parseInt(env("EVAL_REPETITIONS", "1"));
        Path reportDir = Path.of(env("EVAL_REPORT_DIR", "target/eval-reports"));

        OpenAiApi api = new OpenAiApi(baseUrl, apiKey);
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .withModel(model)
                .withTemperature(0.2)
                .build();
        ChatClient chatClient = ChatClient.builder(new OpenAiChatModel(api, options)).build();

        PromptTemplateProvider prompts = new PromptTemplateProvider();
        AiIntentExtractor extractor = new AiIntentExtractor(new StructuredOutputMapper());
        ObjectMapper objectMapper = new ObjectMapper();

        IntentExtractionSubject subject = (prompt, config) ->
                invoke(chatClient, prompts, extractor, objectMapper, prompt, config);

        EvalDataset dataset = new EvalDatasetLoader().loadClasspath(
                env("EVAL_DATASET", "eval/datasets/intent-extraction-v2.json"));
        EvalRunConfig config = new EvalRunConfig(
                repetitions,
                Duration.ofSeconds(60),
                1,
                promptVersion,
                "openai-compatible",
                model,
                Optional.of(0.2),
                reportDir,
                true);

        EvalRunReport report = new IntentExtractionEvalRunner(subject, GraderRegistry.intentDefaults())
                .run(dataset, config);

        Path json = new JsonEvalReportWriter().write(report, reportDir);
        Path md = new MarkdownEvalReportWriter().write(report, reportDir);
        System.out.println("Live intent evaluation finished.");
        System.out.println("Pass rate: " + String.format("%.1f%%", report.casePassRate() * 100));
        System.out.println("JSON report: " + json.toAbsolutePath());
        System.out.println("Markdown report: " + md.toAbsolutePath());
        System.exit(report.failedCases() == 0 ? 0 : 1);
    }

    private static IntentExtractionOutcome invoke(
            ChatClient chatClient,
            PromptTemplateProvider prompts,
            AiIntentExtractor extractor,
            ObjectMapper objectMapper,
            String prompt,
            EvalRunConfig config) {
        Instant start = Instant.now();
        try {
            if (prompt == null || prompt.isBlank()) {
                throw new AiServiceException("Empty prompt");
            }
            String template = prompts.getIntentExtractionTemplate(config.promptVersion());
            String rendered = prompts.render(template, prompt);
            String raw = chatClient.prompt().user(rendered).call().content();
            JsonNode json = objectMapper.readTree(stripCodeFences(raw));
            PlaylistIntent intent = extractor.extract(json);
            return IntentExtractionOutcome.ok(
                    intent, Duration.between(start, Instant.now()), UsageMetrics.unavailable());
        } catch (AiServiceException ex) {
            return IntentExtractionOutcome.failure(
                    "AI_SERVICE",
                    ex.getMessage(),
                    Duration.between(start, Instant.now()),
                    UsageMetrics.unavailable());
        } catch (Exception ex) {
            return IntentExtractionOutcome.failure(
                    "PROVIDER_ERROR",
                    ex.getMessage(),
                    Duration.between(start, Instant.now()),
                    UsageMetrics.unavailable());
        }
    }

    private static String stripCodeFences(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("```")) {
            int firstNl = trimmed.indexOf('\n');
            int lastFence = trimmed.lastIndexOf("```");
            if (firstNl > 0 && lastFence > firstNl) {
                return trimmed.substring(firstNl + 1, lastFence).trim();
            }
        }
        return trimmed;
    }

    private static String env(String key, String defaultValue) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
