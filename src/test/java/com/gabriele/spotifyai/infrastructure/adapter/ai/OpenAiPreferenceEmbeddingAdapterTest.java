package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.infrastructure.config.properties.PreferenceProperties;
import com.gabriele.spotifyai.shared.exception.PreferenceEmbeddingException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("OpenAiPreferenceEmbeddingAdapter")
class OpenAiPreferenceEmbeddingAdapterTest {

    @Mock
    private org.springframework.ai.embedding.EmbeddingModel embeddingModel;

    private OpenAiPreferenceEmbeddingAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new OpenAiPreferenceEmbeddingAdapter(embeddingModel, new PreferenceProperties());
    }

    @Test
    @DisplayName("shouldRequestTheApprovedModelAndAccept1536Values")
    void shouldRequestTheApprovedModelAndAccept1536Values() {
        float[] raw = new float[1536];
        raw[0] = 0.5f;
        when(embeddingModel.call(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new EmbeddingResponse(List.of(new Embedding(raw, 0))));

        EmbeddingVector vector = adapter.embed("I enjoy atmospheric music.");

        ArgumentCaptor<EmbeddingRequest> request = ArgumentCaptor.forClass(EmbeddingRequest.class);
        org.mockito.Mockito.verify(embeddingModel).call(request.capture());
        assertThat(request.getValue().getInstructions()).containsExactly("I enjoy atmospheric music.");
        assertThat(request.getValue().getOptions().getModel()).isEqualTo("text-embedding-3-small");
        assertThat(request.getValue().getOptions().getDimensions()).isEqualTo(1536);
        assertThat(vector.dimensions()).isEqualTo(1536);
        assertThat(vector.model()).isEqualTo("text-embedding-3-small");
        assertThat(vector.values()[0]).isEqualTo(0.5f);
    }

    @Test
    @DisplayName("shouldRejectABlankPreferenceBeforeCallingTheProvider")
    void shouldRejectABlankPreferenceBeforeCallingTheProvider() {
        assertThatThrownBy(() -> adapter.embed("  "))
                .isInstanceOf(PreferenceEmbeddingException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_INPUT")
                .hasFieldOrPropertyWithValue("permanent", true);
        verifyNoInteractions(embeddingModel);
    }

    @Test
    @DisplayName("shouldRejectAVectorWhoseLengthIsNot1536")
    void shouldRejectAVectorWhoseLengthIsNot1536() {
        when(embeddingModel.call(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new EmbeddingResponse(List.of(new Embedding(new float[] {0.1f, 0.2f}, 0))));

        assertThatThrownBy(() -> adapter.embed("I enjoy jazz."))
                .isInstanceOf(PreferenceEmbeddingException.class)
                .hasFieldOrPropertyWithValue("errorCode", "DIMENSION_MISMATCH")
                .hasFieldOrPropertyWithValue("permanent", true);
    }

    @Test
    @DisplayName("shouldRejectAnEmptyProviderResult")
    void shouldRejectAnEmptyProviderResult() {
        when(embeddingModel.call(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new EmbeddingResponse(List.of()));

        assertThatThrownBy(() -> adapter.embed("I enjoy jazz."))
                .isInstanceOf(PreferenceEmbeddingException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_RESPONSE");
    }

    @Test
    @DisplayName("shouldClassifyAuthenticationAsPermanentWithoutTheResponseBody")
    void shouldClassifyAuthenticationAsPermanentWithoutTheResponseBody() {
        byte[] body = "sk-live-secret-must-not-leak".getBytes(StandardCharsets.UTF_8);
        when(embeddingModel.call(org.mockito.ArgumentMatchers.any())).thenThrow(
                HttpClientErrorException.create(
                        HttpStatus.UNAUTHORIZED, "unauthorized", HttpHeaders.EMPTY, body, StandardCharsets.UTF_8));

        assertThatThrownBy(() -> adapter.embed("I enjoy jazz."))
                .isInstanceOf(PreferenceEmbeddingException.class)
                .hasFieldOrPropertyWithValue("errorCode", "AUTHENTICATION")
                .hasFieldOrPropertyWithValue("permanent", true)
                .hasMessageNotContaining("sk-live-secret");
    }

    @Test
    @DisplayName("shouldClassifyRateLimitAndOutageAsTransient")
    void shouldClassifyRateLimitAndOutageAsTransient() {
        when(embeddingModel.call(org.mockito.ArgumentMatchers.any()))
                .thenThrow(HttpClientErrorException.create(
                        HttpStatus.TOO_MANY_REQUESTS, "slow down", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8))
                .thenThrow(HttpServerErrorException.create(
                        HttpStatus.BAD_GATEWAY, "down", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8))
                .thenThrow(new ResourceAccessException("connect timed out talking to secret-host"));

        assertThatThrownBy(() -> adapter.embed("I enjoy jazz."))
                .hasFieldOrPropertyWithValue("errorCode", "RATE_LIMIT")
                .hasFieldOrPropertyWithValue("permanent", false);
        assertThatThrownBy(() -> adapter.embed("I enjoy jazz."))
                .hasFieldOrPropertyWithValue("errorCode", "PROVIDER_UNAVAILABLE")
                .hasFieldOrPropertyWithValue("permanent", false);
        assertThatThrownBy(() -> adapter.embed("I enjoy jazz."))
                .hasFieldOrPropertyWithValue("errorCode", "TIMEOUT")
                .hasFieldOrPropertyWithValue("permanent", false)
                .hasMessageNotContaining("secret-host");
    }
}
