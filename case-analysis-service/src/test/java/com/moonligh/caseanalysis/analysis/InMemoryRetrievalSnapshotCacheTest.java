package com.moonligh.caseanalysis.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class InMemoryRetrievalSnapshotCacheTest {

    @Test
    void sameSessionAndRevisionLoadsOnceAndDedupesStatutes() {
        InMemoryRetrievalSnapshotCache cache = new InMemoryRetrievalSnapshotCache();
        AtomicInteger loads = new AtomicInteger();
        RetrievalSnapshot first = cache.getOrLoad("sess-1", "fact-v1", () -> {
            loads.incrementAndGet();
            return RetrievalSnapshot.of(
                    "sess-1",
                    "fact-v1",
                    List.of("民法典+第526条", "民法典+526", "合同法+第60条"),
                    List.of("（2020）苏05民终1号"));
        });
        RetrievalSnapshot second = cache.getOrLoad("sess-1", "fact-v1", () -> {
            loads.incrementAndGet();
            return RetrievalSnapshot.of("sess-1", "fact-v1", List.of("should-not-load"), List.of());
        });

        assertEquals(1, loads.get());
        assertSame(first, second);
        assertEquals(List.of("民法典+第526条", "合同法+第60条"), first.statuteKeys());
    }

    @Test
    void revisionChangeDoesNotReuseStaleHits() {
        InMemoryRetrievalSnapshotCache cache = new InMemoryRetrievalSnapshotCache();
        cache.getOrLoad("sess-1", "fact-v1", () -> RetrievalSnapshot.of("sess-1", "fact-v1", List.of("old"), List.of()));
        RetrievalSnapshot next = cache.getOrLoad(
                "sess-1", "fact-v2", () -> RetrievalSnapshot.of("sess-1", "fact-v2", List.of("new"), List.of()));
        assertEquals(List.of("new"), next.statuteKeys());
    }
}
