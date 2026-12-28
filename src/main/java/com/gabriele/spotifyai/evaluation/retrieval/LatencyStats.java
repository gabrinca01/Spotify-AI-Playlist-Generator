package com.gabriele.spotifyai.evaluation.retrieval;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Accumulates stage latencies for opt-in retrieval benchmarks.
 */
public final class LatencyStats {

    private final List<Long> samplesNanos = new ArrayList<>();
    private long failures;

    public synchronized void recordSuccess(long nanos) {
        samplesNanos.add(Math.max(0L, nanos));
    }

    public synchronized void recordFailure() {
        failures++;
    }

    public synchronized int count() {
        return samplesNanos.size();
    }

    public synchronized long failures() {
        return failures;
    }

    public synchronized double meanMs() {
        if (samplesNanos.isEmpty()) {
            return 0d;
        }
        long sum = 0L;
        for (long sample : samplesNanos) {
            sum += sample;
        }
        return sum / 1_000_000d / samplesNanos.size();
    }

    public synchronized double percentileMs(double percentile) {
        if (samplesNanos.isEmpty()) {
            return 0d;
        }
        List<Long> sorted = new ArrayList<>(samplesNanos);
        Collections.sort(sorted);
        double rank = Math.min(1d, Math.max(0d, percentile)) * (sorted.size() - 1);
        int low = (int) Math.floor(rank);
        int high = (int) Math.ceil(rank);
        if (low == high) {
            return sorted.get(low) / 1_000_000d;
        }
        double weight = rank - low;
        return (sorted.get(low) * (1d - weight) + sorted.get(high) * weight) / 1_000_000d;
    }

    public synchronized double minMs() {
        if (samplesNanos.isEmpty()) {
            return 0d;
        }
        return Collections.min(samplesNanos) / 1_000_000d;
    }

    public synchronized double maxMs() {
        if (samplesNanos.isEmpty()) {
            return 0d;
        }
        return Collections.max(samplesNanos) / 1_000_000d;
    }

    public synchronized Snapshot snapshot() {
        return new Snapshot(
                count(),
                failures(),
                meanMs(),
                percentileMs(0.50d),
                percentileMs(0.95d),
                percentileMs(0.99d),
                minMs(),
                maxMs());
    }

    public record Snapshot(
            int requests,
            long failures,
            double meanMs,
            double p50Ms,
            double p95Ms,
            double p99Ms,
            double minMs,
            double maxMs) {

        public String summaryLine(String label) {
            return String.format(Locale.ROOT,
                    "%s: n=%d failures=%d mean=%.2fms p50=%.2fms p95=%.2fms p99=%.2fms min=%.2fms max=%.2fms",
                    label, requests, failures, meanMs, p50Ms, p95Ms, p99Ms, minMs, maxMs);
        }
    }
}
