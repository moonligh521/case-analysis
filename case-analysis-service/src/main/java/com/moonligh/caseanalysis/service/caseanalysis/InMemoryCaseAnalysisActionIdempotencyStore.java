package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisActionRecord;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("test")
public class InMemoryCaseAnalysisActionIdempotencyStore implements CaseAnalysisActionIdempotencyStore {

    private static final Duration DEFAULT_TTL = Duration.ofHours(6);
    private static final int DEFAULT_MAX_ENTRIES = 10_000;

    private final ConcurrentHashMap<Key, CaseAnalysisActionRecord> records = new ConcurrentHashMap<>();
    private final Duration ttl;
    private final int maxEntries;
    private final Clock clock;

    public InMemoryCaseAnalysisActionIdempotencyStore() {
        this(DEFAULT_TTL, DEFAULT_MAX_ENTRIES, Clock.systemUTC());
    }

    public InMemoryCaseAnalysisActionIdempotencyStore(Duration ttl, int maxEntries, Clock clock) {
        this.ttl = ttl == null || ttl.isNegative() || ttl.isZero() ? DEFAULT_TTL : ttl;
        this.maxEntries = Math.max(1, maxEntries);
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    @Override
    public Optional<CaseAnalysisActionRecord> find(String sessionId, String actionId) {
        cleanup();
        return Optional.ofNullable(records.get(new Key(sessionId, actionId)));
    }

    @Override
    public boolean claim(CaseAnalysisActionRecord record) {
        cleanup();
        Key key = new Key(record.sessionId(), record.actionId());
        boolean claimed = records.putIfAbsent(key, record) == null;
        if (claimed) {
            enforceBound();
        }
        return claimed;
    }

    @Override
    public void update(CaseAnalysisActionRecord record) {
        records.replace(new Key(record.sessionId(), record.actionId()), record);
    }

    int size() {
        cleanup();
        return records.size();
    }

    private void cleanup() {
        Instant cutoff = clock.instant().minus(ttl);
        records.entrySet().removeIf(entry -> entry.getValue().updatedAt().isBefore(cutoff));
    }

    private void enforceBound() {
        while (records.size() > maxEntries) {
            records.entrySet().stream()
                    .min(Comparator.comparing(entry -> entry.getValue().updatedAt()))
                    .ifPresent(entry -> records.remove(entry.getKey(), entry.getValue()));
        }
    }

    private record Key(String sessionId, String actionId) {
    }
}
