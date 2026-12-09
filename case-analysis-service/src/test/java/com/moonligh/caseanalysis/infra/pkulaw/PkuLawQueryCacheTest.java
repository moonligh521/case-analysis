package com.moonligh.caseanalysis.infra.pkulaw;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class PkuLawQueryCacheTest {

    @Test
    void sameQueryLoadsOnceWithinTtl() {
        PkuLawQueryCache cache = new PkuLawQueryCache(60_000L);
        AtomicInteger loads = new AtomicInteger();
        DocumentPanelItem item = new DocumentPanelItem();
        item.setTitle("命中");

        List<DocumentPanelItem> first = cache.getOrLoad("case:search", "买卖合同", () -> {
            loads.incrementAndGet();
            return List.of(item);
        });
        List<DocumentPanelItem> second = cache.getOrLoad("case:search", "买卖合同", () -> {
            loads.incrementAndGet();
            return List.of(item);
        });

        assertEquals(1, loads.get());
        assertEquals(1, first.size());
        assertEquals(1, second.size());
        assertEquals("命中", second.get(0).getTitle());
    }
}
