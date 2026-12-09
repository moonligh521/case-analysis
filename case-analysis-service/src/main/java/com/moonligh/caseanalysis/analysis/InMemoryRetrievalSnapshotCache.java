package com.moonligh.caseanalysis.analysis;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** 进程内检索缓存。P06–P10 并行共享同一 fact revision 的命中。 */
public final class InMemoryRetrievalSnapshotCache implements RetrievalSnapshotCache {

    private final ConcurrentHashMap<String, RetrievalSnapshot> cache = new ConcurrentHashMap<>();

    @Override
    public RetrievalSnapshot getOrLoad(String sessionId, String inputRevision, Supplier<RetrievalSnapshot> loader) {
        String key = (sessionId == null ? "" : sessionId) + ":" + (inputRevision == null ? "" : inputRevision);
        return cache.computeIfAbsent(key, ignored -> loader == null ? null : loader.get());
    }
}
