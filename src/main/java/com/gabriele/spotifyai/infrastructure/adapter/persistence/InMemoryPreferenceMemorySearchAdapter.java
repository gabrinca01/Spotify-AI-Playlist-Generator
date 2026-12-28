package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.application.dto.result.PreferenceMemoryMatch;
import com.gabriele.spotifyai.application.port.out.PreferenceMemorySearchPort;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.domain.user.UserId;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Test-profile search. Results are seeded by the test. The query text is not stored.
 */
@Profile("test")
@Primary
@Component
public class InMemoryPreferenceMemorySearchAdapter implements PreferenceMemorySearchPort {

    private final Map<UserId, List<PreferenceMemoryMatch>> results = new ConcurrentHashMap<>();
    private final List<SearchCall> calls = new ArrayList<>();

    @Override
    public synchronized List<PreferenceMemoryMatch> search(UserId owner, EmbeddingVector query, int limit) {
        calls.add(new SearchCall(owner, query.model(), limit));
        return results.getOrDefault(owner, List.of()).stream().limit(limit).toList();
    }

    public synchronized void seed(UserId owner, List<PreferenceMemoryMatch> matches) {
        results.put(owner, List.copyOf(matches));
    }

    public synchronized void clear() {
        results.clear();
        calls.clear();
    }

    public synchronized List<SearchCall> calls() {
        return List.copyOf(calls);
    }

    public record SearchCall(UserId owner, String model, int limit) {
    }
}
