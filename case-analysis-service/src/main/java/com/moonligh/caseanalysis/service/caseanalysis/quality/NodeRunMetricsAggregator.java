package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 聚合 nodeRuns 的可观测指标，输出 P50/P95。 */
public final class NodeRunMetricsAggregator {

    private NodeRunMetricsAggregator() {}

    public static Map<String, Object> summarize(List<NodeRunRecord> runs) {
        Map<String, Object> out = new LinkedHashMap<>();
        List<Long> elapsed = new ArrayList<>();
        int cancelled = 0;
        int failed = 0;
        int cacheHits = 0;
        if (runs != null) {
            for (NodeRunRecord run : runs) {
                if (run == null) continue;
                Long ms = run.getElapsedMs();
                if (ms == null && run.getMeta() != null && run.getMeta().get("elapsedMs") instanceof Number n) {
                    ms = n.longValue();
                }
                if (ms != null && ms >= 0) elapsed.add(ms);
                if (Boolean.TRUE.equals(run.getCancelled()) || "CANCELLED".equals(run.getStatus())) cancelled++;
                if ("FAILED".equals(run.getStatus())) failed++;
                if (Boolean.TRUE.equals(run.getCacheHit())) cacheHits++;
            }
        }
        elapsed.sort(Comparator.naturalOrder());
        out.put("sampleSize", elapsed.size());
        out.put("p50Ms", percentile(elapsed, 0.50));
        out.put("p95Ms", percentile(elapsed, 0.95));
        out.put("cancelledCount", cancelled);
        out.put("failedCount", failed);
        out.put("cacheHitCount", cacheHits);
        return out;
    }

    private static Long percentile(List<Long> sorted, double p) {
        if (sorted == null || sorted.isEmpty()) return null;
        int idx = Math.min(sorted.size() - 1, Math.max(0, (int) Math.ceil(p * sorted.size()) - 1));
        return sorted.get(idx);
    }
}
