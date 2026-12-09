package com.moonligh.caseanalysis.service.caseanalysis.quality;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import lombok.extern.slf4j.Slf4j;

/** 阶段三交付口径轻量指标（可后续接 Micrometer）。 */
@Slf4j
public final class DeliveryQualityMetrics {

    private static final ConcurrentHashMap<String, AtomicLong> COUNTERS = new ConcurrentHashMap<>();

    private DeliveryQualityMetrics() {}

    public static void recordAdmissionReady() {
        increment("delivery_admission_ready_total");
    }

    public static void recordAdmissionBlocked(String status) {
        increment("delivery_admission_blocked_total|" + safe(status));
    }

    public static void recordP03ScoreGe85AndReady() {
        increment("delivery_p03_ready_score_ge85_total");
    }

    public static void recordSupplementResolved(int count) {
        if (count <= 0) {
            return;
        }
        COUNTERS.computeIfAbsent("delivery_supplement_resolved_total", k -> new AtomicLong())
                .addAndGet(count);
    }

    public static long get(String key) {
        AtomicLong v = COUNTERS.get(key);
        return v == null ? 0L : v.get();
    }

    public static void resetForTests() {
        COUNTERS.clear();
    }

    private static void increment(String key) {
        COUNTERS.computeIfAbsent(key, k -> new AtomicLong()).incrementAndGet();
        log.debug("delivery metric {}", key);
    }

    private static String safe(String s) {
        return s == null || s.isBlank() ? "unknown" : s.trim().replace('|', '_');
    }
}
