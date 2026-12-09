package com.moonligh.caseanalysis.infra.pkulaw;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 进程内短时 query 缓存：同一语义 query 在 TTL 内不重复打 MCP。
 * 覆盖争议并行、成果双路、repair 重跑的重复查询。
 */
@Component
public class PkuLawQueryCache {

    private static final long DEFAULT_TTL_MS = 30 * 60_000L;

    private final ConcurrentHashMap<String, Entry> cache = new ConcurrentHashMap<>();
    private final long ttlMs;

    public PkuLawQueryCache() {
        this(DEFAULT_TTL_MS);
    }

    PkuLawQueryCache(long ttlMs) {
        this.ttlMs = Math.max(1_000L, ttlMs);
    }

    public List<DocumentPanelItem> getOrLoad(String kind, String query, Supplier<List<DocumentPanelItem>> loader) {
        if (!StringUtils.hasText(kind) || !StringUtils.hasText(query) || loader == null) {
            return loader == null ? List.of() : safeCopy(loader.get());
        }
        String key = kind.trim() + '\u0001' + query.trim();
        long now = System.currentTimeMillis();
        Entry hit = cache.get(key);
        if (hit != null && now - hit.epochMs() <= ttlMs) {
            return safeCopy(hit.items());
        }
        List<DocumentPanelItem> loaded = safeCopy(loader.get());
        cache.put(key, new Entry(now, loaded));
        evictExpired(now);
        return safeCopy(loaded);
    }

    public void clear() {
        cache.clear();
    }

    int size() {
        return cache.size();
    }

    private void evictExpired(long now) {
        if (cache.size() < 256) {
            return;
        }
        for (Map.Entry<String, Entry> e : cache.entrySet()) {
            if (e.getValue() != null && now - e.getValue().epochMs() > ttlMs) {
                cache.remove(e.getKey(), e.getValue());
            }
        }
    }

    private static List<DocumentPanelItem> safeCopy(List<DocumentPanelItem> items) {
        if (items == null || items.isEmpty()) {
            return new ArrayList<>();
        }
        return new ArrayList<>(items);
    }

    private record Entry(long epochMs, List<DocumentPanelItem> items) {}
}
