package com.moonligh.caseanalysis.analysis;

import java.util.function.Supplier;

/** 同一 session+inputRevision 的检索快照缓存。revision 变化不得复用。 */
public interface RetrievalSnapshotCache {

    RetrievalSnapshot getOrLoad(String sessionId, String inputRevision, Supplier<RetrievalSnapshot> loader);
}
