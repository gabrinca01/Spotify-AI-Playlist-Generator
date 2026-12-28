package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.gabriele.spotifyai.application.preference.RerankCandidate;
import com.gabriele.spotifyai.application.preference.RerankedMemory;
import com.gabriele.spotifyai.shared.exception.PreferenceRerankException;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Local cross-encoder reranker")
class LocalCrossEncoderRerankerAdapterTest {

    private static final String QUERY = "I need a recipe for baking bread.";
    private static final String SONG = "I like songs that mention bread.";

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
    @DisplayName("shouldReturnEveryScoreInTheOriginalOrder")
    void shouldReturnEveryScoreInTheOriginalOrder() throws Exception {
        server.enqueue(json("{\"results\":[{\"index\":1,\"relevance_score\":2.117},{\"index\":0,\"relevance_score\":0.301}]}"));
        LocalCrossEncoderRerankerAdapter adapter = adapter(2);

        List<RerankedMemory> scored = adapter.rerank(QUERY, List.of(
                new RerankCandidate("song", SONG, 1),
                new RerankCandidate("recipe", "A note about baking.", 2)));

        assertThat(scored).containsExactly(
                new RerankedMemory("song", 0.301d, 1),
                new RerankedMemory("recipe", 2.117d, 2));
        RecordedRequest request = server.takeRequest();
        assertThat(request.getPath()).isEqualTo("/v1/rerank");
        String body = request.getBody().readUtf8();
        assertThat(body).contains("\"top_n\":2").contains("\"model\":\"bge-reranker-v2-m3\"");
        assertThat(server.getRequestCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("shouldScoreEveryBatchAndKeepNegativeLogits")
    void shouldScoreEveryBatchAndKeepNegativeLogits() throws Exception {
        server.enqueue(json("{\"results\":[{\"index\":0,\"relevance_score\":0.1},{\"index\":1,\"relevance_score\":2.0}]}"));
        server.enqueue(json("{\"results\":[{\"index\":1,\"relevance_score\":-1.5},{\"index\":0,\"relevance_score\":0.4}]}"));
        server.enqueue(json("{\"results\":[{\"index\":0,\"relevance_score\":3.5}]}"));
        LocalCrossEncoderRerankerAdapter adapter = adapter(2);

        List<RerankedMemory> scored = adapter.rerank(QUERY, List.of(
                candidate("a", 1), candidate("b", 2), candidate("c", 3), candidate("d", 4), candidate("e", 5)));

        assertThat(scored).extracting(RerankedMemory::memoryId).containsExactly("a", "b", "c", "d", "e");
        assertThat(scored).extracting(RerankedMemory::score).containsExactly(0.1d, 2.0d, 0.4d, -1.5d, 3.5d);
        assertThat(server.getRequestCount()).isEqualTo(3);
        assertThat(server.takeRequest().getBody().readUtf8()).contains("\"top_n\":2");
        assertThat(server.takeRequest().getBody().readUtf8()).contains("\"top_n\":2");
        assertThat(server.takeRequest().getBody().readUtf8()).contains("\"top_n\":1");
    }

    @Test
    @DisplayName("shouldNotCallTheRuntimeForAnEmptyCandidateList")
    void shouldNotCallTheRuntimeForAnEmptyCandidateList() {
        LocalCrossEncoderRerankerAdapter adapter = adapter(8);

        assertThat(adapter.rerank(QUERY, List.of())).isEmpty();
        assertThat(server.getRequestCount()).isZero();
    }

    @Test
    @DisplayName("shouldReportThatTheRuntimeIsNotReachable")
    void shouldReportThatTheRuntimeIsNotReachable() {
        RestClient client = LocalCrossEncoderRerankerAdapter.client("http://127.0.0.1:1", Duration.ofSeconds(2));
        LocalCrossEncoderRerankerAdapter adapter =
                new LocalCrossEncoderRerankerAdapter(client, "bge-reranker-v2-m3", 8);

        assertThatThrownBy(() -> adapter.rerank(QUERY, List.of(candidate("a", 1))))
                .isInstanceOf(PreferenceRerankException.class)
                .hasFieldOrPropertyWithValue("errorCode", "PROVIDER_UNAVAILABLE")
                .hasMessageNotContaining(QUERY)
                .hasMessageNotContaining(SONG);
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
            RestClient client = LocalCrossEncoderRerankerAdapter.client(
                    "http://127.0.0.1:" + socket.getLocalPort(), Duration.ofMillis(200));
            LocalCrossEncoderRerankerAdapter adapter =
                    new LocalCrossEncoderRerankerAdapter(client, "bge-reranker-v2-m3", 8);

            assertThatThrownBy(() -> adapter.rerank(QUERY, List.of(candidate("a", 1))))
                    .isInstanceOf(PreferenceRerankException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "TIMEOUT")
                    .hasMessageNotContaining(QUERY)
                    .hasMessageNotContaining(SONG);
        }
    }

    @Test
    @DisplayName("shouldRejectANonFiniteScore")
    void shouldRejectANonFiniteScore() {
        server.enqueue(json("{\"results\":[{\"index\":0,\"relevance_score\":NaN}]}"));
        LocalCrossEncoderRerankerAdapter adapter = adapter(8);

        assertThatThrownBy(() -> adapter.rerank(QUERY, List.of(candidate("a", 1))))
                .isInstanceOf(PreferenceRerankException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_RESPONSE")
                .hasMessageNotContaining(QUERY)
                .hasMessageNotContaining(SONG);
    }

    @Test
    @DisplayName("shouldRejectAResponseThatDropsACandidate")
    void shouldRejectAResponseThatDropsACandidate() {
        server.enqueue(json("{\"results\":[{\"index\":0,\"relevance_score\":1.0}]}"));
        LocalCrossEncoderRerankerAdapter adapter = adapter(8);

        assertThatThrownBy(() -> adapter.rerank(QUERY, List.of(candidate("a", 1), candidate("b", 2))))
                .isInstanceOf(PreferenceRerankException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_RESPONSE");
    }

    private LocalCrossEncoderRerankerAdapter adapter(int batchSize) {
        return new LocalCrossEncoderRerankerAdapter(
                LocalCrossEncoderRerankerAdapter.client(server.url("/").toString(), Duration.ofSeconds(2)),
                "bge-reranker-v2-m3",
                batchSize);
    }

    private static RerankCandidate candidate(String id, int rank) {
        return new RerankCandidate(id, "Synthetic preference " + id, rank);
    }

    private static MockResponse json(String body) {
        return new MockResponse().setHeader("Content-Type", "application/json").setBody(body);
    }
}
