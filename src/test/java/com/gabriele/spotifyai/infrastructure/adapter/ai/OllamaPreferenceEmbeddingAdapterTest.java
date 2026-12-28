package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.shared.exception.PreferenceEmbeddingException;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import com.gabriele.spotifyai.infrastructure.config.properties.PreferenceProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Ollama preference embeddings")
class OllamaPreferenceEmbeddingAdapterTest {

    private static final String TEXT = "I enjoy energetic music when exercising.";

    private final MockWebServer server = new MockWebServer();

    @BeforeEach
    void start() throws Exception {
        server.start();
    }

    @AfterEach
    void stop() throws Exception {
        server.shutdown();
    }

    @Test
    @DisplayName("shouldExtract1024ValuesFromTheEmbedEndpoint")
    void shouldExtract1024ValuesFromTheEmbedEndpoint() throws Exception {
        server.enqueue(new MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody(body("bge-m3:latest", 1024, "0.25")));
        OllamaPreferenceEmbeddingAdapter adapter = adapter(server.getPort(), Duration.ofSeconds(2));

        EmbeddingVector vector = adapter.embed(TEXT);

        assertThat(vector.model()).isEqualTo("bge-m3");
        assertThat(vector.dimensions()).isEqualTo(1024);
        assertThat(vector.values()[0]).isEqualTo(0.25f);
        assertThat(vector.values()[1023]).isEqualTo(0.25f);
        RecordedRequest request = server.takeRequest();
        assertThat(request.getPath()).isEqualTo("/api/embed");
        assertThat(request.getBody().readUtf8()).contains("\"model\":\"bge-m3\"").contains(TEXT);
    }

    @Test
    @DisplayName("shouldRejectAMalformedResponse")
    void shouldRejectAMalformedResponse() throws Exception {
        server.enqueue(new MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("{\"model\":\"bge-m3\"}"));
        OllamaPreferenceEmbeddingAdapter adapter = adapter(server.getPort(), Duration.ofSeconds(2));

        assertThatThrownBy(() -> adapter.embed(TEXT))
                .isInstanceOf(PreferenceEmbeddingException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_RESPONSE")
                .hasMessageNotContaining(TEXT);
    }

    @Test
    @DisplayName("shouldReportThatOllamaIsNotReachable")
    void shouldReportThatOllamaIsNotReachable() {
        RestClient client = OllamaPreferenceEmbeddingAdapter.client("http://127.0.0.1:1", Duration.ofSeconds(2));
        OllamaPreferenceEmbeddingAdapter adapter = new OllamaPreferenceEmbeddingAdapter(client, "bge-m3", 1024);

        assertThatThrownBy(() -> adapter.embed(TEXT))
                .isInstanceOf(PreferenceEmbeddingException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PROVIDER_UNAVAILABLE")
                .hasMessageContaining("not reachable")
                .hasMessageNotContaining(TEXT);
    }

    @Test
    @DisplayName("shouldReportATimeout")
    void shouldReportATimeout() throws Exception {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Thread accepted = new Thread(() -> {
                try (Socket ignored = socket.accept()) {
                    Thread.sleep(5_000);
                } catch (Exception ignored) {
                    Thread.currentThread().interrupt();
                }
            });
            accepted.setDaemon(true);
            accepted.start();
            RestClient client = OllamaPreferenceEmbeddingAdapter.client(
                    "http://127.0.0.1:" + socket.getLocalPort(), Duration.ofMillis(200));
            OllamaPreferenceEmbeddingAdapter adapter =
                    new OllamaPreferenceEmbeddingAdapter(client, "bge-m3", 1024);

            assertThatThrownBy(() -> adapter.embed(TEXT))
                    .isInstanceOf(PreferenceEmbeddingException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "TIMEOUT")
                    .hasMessageNotContaining(TEXT);
        }
    }

    @Test
    @DisplayName("shouldRejectANonFiniteValue")
    void shouldRejectANonFiniteValue() throws Exception {
        server.enqueue(new MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("{\"model\":\"bge-m3\",\"embeddings\":[[NaN," + "0.1,".repeat(1022) + "0.1]]}"));
        OllamaPreferenceEmbeddingAdapter adapter = adapter(server.getPort(), Duration.ofSeconds(2));

        assertThatThrownBy(() -> adapter.embed(TEXT))
                .isInstanceOf(PreferenceEmbeddingException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_RESPONSE")
                .hasMessageNotContaining(TEXT);
    }

    @Test
    @DisplayName("shouldRejectAVectorThatDoesNotMatchTheDeclaredLength")
    void shouldRejectAVectorThatDoesNotMatchTheDeclaredLength() throws Exception {
        server.enqueue(new MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody(body("bge-m3", 3, "0.1")));
        OllamaPreferenceEmbeddingAdapter adapter = adapter(server.getPort(), Duration.ofSeconds(2));

        assertThatThrownBy(() -> adapter.embed(TEXT))
                .isInstanceOf(PreferenceEmbeddingException.class)
                .hasFieldOrPropertyWithValue("errorCode", "DIMENSION_MISMATCH")
                .hasMessageNotContaining(TEXT);
    }

    private OllamaPreferenceEmbeddingAdapter adapter(int port, Duration timeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeout);
        factory.setReadTimeout(timeout);
        RestClient client = RestClient.builder()
                .baseUrl("http://127.0.0.1:" + port)
                .requestFactory(factory)
                .build();
        return new OllamaPreferenceEmbeddingAdapter(client, "bge-m3", 1024);
    }

    @Test
    @DisplayName("shouldMarkTheSpringConstructorAutowiredWhenTestConstructorsExist")
    void shouldMarkTheSpringConstructorAutowiredWhenTestConstructorsExist() throws Exception {
        var constructor = OllamaPreferenceEmbeddingAdapter.class.getConstructor(PreferenceProperties.class);
        assertThat(constructor.getAnnotation(Autowired.class)).isNotNull();
    }

    private static String body(String model, int dimensions, String value) {
        StringBuilder numbers = new StringBuilder();
        for (int i = 0; i < dimensions; i++) {
            if (i > 0) {
                numbers.append(',');
            }
            numbers.append(value);
        }
        return "{\"model\":\"" + model + "\",\"embeddings\":[[" + numbers + "]]}";
    }
}
