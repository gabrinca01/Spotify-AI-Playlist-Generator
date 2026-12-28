package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.result.PreferenceIndexingOutcome;
import com.gabriele.spotifyai.application.port.in.IndexPreferenceMemoryUseCase;
import com.gabriele.spotifyai.application.port.out.PreferenceIndexingMetricsPort;
import com.gabriele.spotifyai.application.port.out.PreferenceIndexingQueuePort;
import com.gabriele.spotifyai.application.preference.IndexingRetryPolicy;
import com.gabriele.spotifyai.application.preference.StaleIndexingClaim;
import com.gabriele.spotifyai.domain.preference.IndexingStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Preference memory indexing worker")
class PreferenceMemoryIndexingWorkerTest {

    private static final Instant NOW = Instant.parse("2026-06-01T00:10:00Z");
    private static final Duration LEASE = Duration.ofMinutes(2);

    private final IndexingRetryPolicy policy = new IndexingRetryPolicy(3, Duration.ofSeconds(30), Duration.ofMinutes(10));
    private final MemoryQueue queue = new MemoryQueue();
    private final RecordingIndex indexing = new RecordingIndex();
    private final RecordingMetrics metrics = new RecordingMetrics();

    private PreferenceMemoryIndexingWorker worker;

    @BeforeEach
    void setUp() {
        worker = worker(true, 10);
    }

    @Test
    @DisplayName("shouldIndexEachDiscoveredPendingMemory")
    void shouldIndexEachDiscoveredPendingMemory() {
        PreferenceMemoryId first = queue.pending(NOW.minusSeconds(20));
        PreferenceMemoryId second = queue.pending(NOW.minusSeconds(10));

        worker.poll();

        assertThat(indexing.ids).containsExactly(first, second);
        assertThat(metrics.indexed).isEqualTo(2);
    }

    @Test
    @DisplayName("shouldContinueTheBatchAfterOneMemoryFails")
    void shouldContinueTheBatchAfterOneMemoryFails() {
        PreferenceMemoryId failing = queue.pending(NOW.minusSeconds(20));
        PreferenceMemoryId next = queue.pending(NOW.minusSeconds(10));
        indexing.failing.add(failing);

        worker.poll();

        assertThat(indexing.ids).containsExactly(failing, next);
        assertThat(metrics.failures).isEqualTo(1);
        assertThat(metrics.indexed).isEqualTo(1);
    }

    @Test
    @DisplayName("shouldDoNothingWhenTheBatchIsEmpty")
    void shouldDoNothingWhenTheBatchIsEmpty() {
        worker.poll();

        assertThat(indexing.ids).isEmpty();
        assertThat(metrics.indexed).isZero();
        assertThat(metrics.requeued).isZero();
        assertThat(metrics.recovered).isZero();
    }

    @Test
    @DisplayName("shouldRespectTheConfiguredBatchLimit")
    void shouldRespectTheConfiguredBatchLimit() {
        worker = worker(true, 2);
        PreferenceMemoryId oldest = queue.pending(NOW.minusSeconds(30));
        PreferenceMemoryId middle = queue.pending(NOW.minusSeconds(20));
        queue.pending(NOW.minusSeconds(10));

        worker.poll();

        assertThat(indexing.ids).containsExactly(oldest, middle);
    }

    @Test
    @DisplayName("shouldNotPollWhenTheWorkerIsDisabled")
    void shouldNotPollWhenTheWorkerIsDisabled() {
        worker = worker(false, 10);
        queue.pending(NOW.minusSeconds(10));

        worker.poll();

        assertThat(queue.calls).isZero();
        assertThat(indexing.ids).isEmpty();
    }

    @Test
    @DisplayName("shouldLeaveAFailureAloneBeforeItsRetryTime")
    void shouldLeaveAFailureAloneBeforeItsRetryTime() {
        PreferenceMemoryId id = queue.failed(1, NOW.plusSeconds(60));

        worker.poll();

        assertThat(indexing.ids).isEmpty();
        assertThat(queue.status(id)).isEqualTo(IndexingStatus.FAILED);
        assertThat(metrics.requeued).isZero();
    }

    @Test
    @DisplayName("shouldRequeueAFailureWhoseRetryTimeHasArrived")
    void shouldRequeueAFailureWhoseRetryTimeHasArrived() {
        PreferenceMemoryId id = queue.failed(1, NOW.minusSeconds(1));

        worker.poll();

        assertThat(metrics.requeued).isEqualTo(1);
        assertThat(indexing.ids).containsExactly(id);
    }

    @Test
    @DisplayName("shouldNotRetryAMemoryThatHasUsedItsAttempts")
    void shouldNotRetryAMemoryThatHasUsedItsAttempts() {
        PreferenceMemoryId id = queue.failed(3, NOW.minusSeconds(1));

        worker.poll();

        assertThat(indexing.ids).isEmpty();
        assertThat(queue.status(id)).isEqualTo(IndexingStatus.FAILED);
        assertThat(metrics.requeued).isZero();
    }

    @Test
    @DisplayName("shouldLeaveARecentProcessingMemoryAlone")
    void shouldLeaveARecentProcessingMemoryAlone() {
        PreferenceMemoryId id = queue.processing(1, NOW.minusSeconds(30));

        worker.poll();

        assertThat(queue.status(id)).isEqualTo(IndexingStatus.PROCESSING);
        assertThat(metrics.recovered).isZero();
        assertThat(indexing.ids).isEmpty();
    }

    @Test
    @DisplayName("shouldScheduleARetryForAStaleProcessingMemory")
    void shouldScheduleARetryForAStaleProcessingMemory() {
        PreferenceMemoryId id = queue.processing(1, NOW.minus(Duration.ofMinutes(5)));

        worker.poll();

        assertThat(metrics.recovered).isEqualTo(1);
        assertThat(queue.status(id)).isEqualTo(IndexingStatus.FAILED);
        assertThat(queue.retryAt(id)).isEqualTo(NOW.plusSeconds(30));
        assertThat(indexing.ids).isEmpty();
    }

    @Test
    @DisplayName("shouldLeaveAStaleMemoryFailedWhenNoAttemptsRemain")
    void shouldLeaveAStaleMemoryFailedWhenNoAttemptsRemain() {
        PreferenceMemoryId id = queue.processing(3, NOW.minus(Duration.ofMinutes(5)));

        worker.poll();

        assertThat(metrics.recovered).isEqualTo(1);
        assertThat(queue.status(id)).isEqualTo(IndexingStatus.FAILED);
        assertThat(queue.retryAt(id)).isNull();
        assertThat(indexing.ids).isEmpty();
    }

    @Test
    @DisplayName("shouldRecoverAStaleMemoryOnlyOnceWhenTwoPollsOverlap")
    void shouldRecoverAStaleMemoryOnlyOnceWhenTwoPollsOverlap() throws Exception {
        queue.processing(1, NOW.minus(Duration.ofMinutes(5)));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CyclicBarrier start = new CyclicBarrier(2);
            queue.gate = start;
            var first = pool.submit(() -> worker.poll());
            var second = pool.submit(() -> worker.poll());
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(metrics.recovered).isEqualTo(1);
    }

    private PreferenceMemoryIndexingWorker worker(boolean enabled, int batchSize) {
        return new PreferenceMemoryIndexingWorker(
                queue, indexing, policy, Clock.fixed(NOW, ZoneOffset.UTC), metrics, enabled, batchSize, LEASE);
    }

    private static final class RecordingIndex implements IndexPreferenceMemoryUseCase {
        private final List<PreferenceMemoryId> ids = new ArrayList<>();
        private final Set<PreferenceMemoryId> failing = new HashSet<>();

        @Override
        public PreferenceIndexingOutcome index(PreferenceMemoryId memoryId) {
            ids.add(memoryId);
            if (failing.contains(memoryId)) {
                throw new IllegalStateException("index failed");
            }
            return PreferenceIndexingOutcome.INDEXED;
        }
    }

    private static final class RecordingMetrics implements PreferenceIndexingMetricsPort {
        private int indexed;
        private int failures;
        private int requeued;
        private int recovered;

        @Override
        public void recordIndexed() {
            indexed++;
        }

        @Override
        public void recordFailure() {
            failures++;
        }

        @Override
        public void recordSkipped() {
        }

        @Override
        public void recordRequeued() {
            requeued++;
        }

        @Override
        public void recordRecovered() {
            recovered++;
        }
    }

    /**
     * In-memory stand-in for the queue port. The conditions match the SQL: due time,
     * attempt budget, and a single winner for requeue and recovery.
     */
    private static final class MemoryQueue implements PreferenceIndexingQueuePort {
        private final List<Row> rows = new ArrayList<>();
        private int calls;
        private CyclicBarrier gate;

        PreferenceMemoryId pending(Instant createdAt) {
            return add(IndexingStatus.PENDING, 0, null, null, createdAt);
        }

        PreferenceMemoryId failed(int attempts, Instant retryAt) {
            return add(IndexingStatus.FAILED, attempts, retryAt, null, NOW);
        }

        PreferenceMemoryId processing(int attempts, Instant startedAt) {
            return add(IndexingStatus.PROCESSING, attempts, null, startedAt, NOW);
        }

        IndexingStatus status(PreferenceMemoryId id) {
            return row(id).status;
        }

        Instant retryAt(PreferenceMemoryId id) {
            return row(id).nextRetryAt;
        }

        private PreferenceMemoryId add(IndexingStatus status, int attempts, Instant retryAt, Instant startedAt, Instant createdAt) {
            Row row = new Row();
            row.id = PreferenceMemoryId.generate();
            row.status = status;
            row.attempts = attempts;
            row.nextRetryAt = retryAt;
            row.processingStartedAt = startedAt;
            row.createdAt = createdAt;
            rows.add(row);
            return row.id;
        }

        @Override
        public synchronized List<PreferenceMemoryId> findPending(int limit) {
            calls++;
            return rows.stream()
                    .filter(row -> row.status == IndexingStatus.PENDING)
                    .sorted(Comparator.comparing((Row row) -> row.createdAt).thenComparing(row -> row.id.value().value()))
                    .limit(limit)
                    .map(row -> row.id)
                    .toList();
        }

        @Override
        public synchronized List<PreferenceMemoryId> findDueRetries(int limit, int maxAttempts, Instant now) {
            calls++;
            return rows.stream()
                    .filter(row -> row.status == IndexingStatus.FAILED)
                    .filter(row -> row.nextRetryAt != null && !row.nextRetryAt.isAfter(now))
                    .filter(row -> row.attempts < maxAttempts)
                    .sorted(Comparator.comparing((Row row) -> row.nextRetryAt))
                    .limit(limit)
                    .map(row -> row.id)
                    .toList();
        }

        @Override
        public List<StaleIndexingClaim> findStaleProcessing(int limit, Instant staleBefore) {
            awaitGate();
            synchronized (this) {
                calls++;
                return stale(limit, staleBefore);
            }
        }

        private List<StaleIndexingClaim> stale(int limit, Instant staleBefore) {
            return rows.stream()
                    .filter(row -> row.status == IndexingStatus.PROCESSING)
                    .filter(row -> row.processingStartedAt != null && row.processingStartedAt.isBefore(staleBefore))
                    .limit(limit)
                    .map(row -> new StaleIndexingClaim(row.id, row.attempts))
                    .toList();
        }

        @Override
        public synchronized boolean requeue(PreferenceMemoryId id, int maxAttempts, Instant now) {
            calls++;
            Row row = row(id);
            if (row.status != IndexingStatus.FAILED || row.nextRetryAt == null || row.nextRetryAt.isAfter(now)
                    || row.attempts >= maxAttempts) {
                return false;
            }
            row.status = IndexingStatus.PENDING;
            row.nextRetryAt = null;
            return true;
        }

        @Override
        public synchronized boolean recoverStale(PreferenceMemoryId id, Instant staleBefore, int attempts, Instant now,
                                                  Instant nextRetryAt, String errorCode) {
            calls++;
            Row row = row(id);
            if (row.status != IndexingStatus.PROCESSING || row.processingStartedAt == null
                    || !row.processingStartedAt.isBefore(staleBefore) || row.attempts != attempts) {
                return false;
            }
            row.status = IndexingStatus.FAILED;
            row.nextRetryAt = nextRetryAt;
            return true;
        }

        private Row row(PreferenceMemoryId id) {
            return rows.stream().filter(candidate -> candidate.id.equals(id)).findFirst().orElseThrow();
        }

        private void awaitGate() {
            if (gate == null) {
                return;
            }
            CyclicBarrier current = gate;
            try {
                current.await(5, TimeUnit.SECONDS);
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        }

        private static final class Row {
            private PreferenceMemoryId id;
            private IndexingStatus status;
            private int attempts;
            private Instant nextRetryAt;
            private Instant processingStartedAt;
            private Instant createdAt;
        }
    }
}
