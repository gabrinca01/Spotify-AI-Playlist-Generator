package com.gabriele.spotifyai.infrastructure.adapter.ai;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.ai.openai.api.OpenAiApi;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * One real call to OpenAI. Excluded from {@code mvn test} by the {@code live-eval} tag.
 *
 * <p>Run it only when you intend to spend an embedding request:
 * {@code mvn -Dgroups=live-eval -DexcludedGroups= -Dtest=OpenAiEmbeddingSmokeTest test}
 * with {@code OPENAI_EMBEDDING_API_KEY} set to an OpenAI key, not the Groq chat key.
 */
@Tag("live-eval")
@EnabledIfEnvironmentVariable(named = "OPENAI_EMBEDDING_API_KEY", matches = "\\S+")
@DisplayName("OpenAI embedding smoke test")
class OpenAiEmbeddingSmokeTest {

    @Test
    @DisplayName("shouldReceive1536FiniteValuesFromTextEmbedding3Small")
    void shouldReceive1536FiniteValuesFromTextEmbedding3Small() {
        OpenAiApi api = new OpenAiApi("https://api.openai.com", System.getenv("OPENAI_EMBEDDING_API_KEY"));
        OpenAiEmbeddingOptions options = OpenAiEmbeddingOptions.builder()
                .withModel("text-embedding-3-small")
                .withDimensions(1536)
                .build();
        OpenAiEmbeddingModel model = new OpenAiEmbeddingModel(api, MetadataMode.NONE, options);

        EmbeddingResponse response = model.call(new EmbeddingRequest(
                List.of("I enjoy atmospheric music and generally prefer discovering less mainstream genres."),
                options));

        float[] values = response.getResults().get(0).getOutput();
        assertThat(values).hasSize(1536);
        for (float value : values) {
            assertThat(Float.isFinite(value)).isTrue();
        }
    }
}
