package com.moonligh.caseanalysis.service.caseanalysis.quality;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import lombok.extern.slf4j.Slf4j;

/** P03 待核项指标（轻量实现，可后续接入 Micrometer）。 */
@Slf4j
public final class PendingCheckMetrics {

    private static final ConcurrentHashMap<String, AtomicLong> COUNTERS = new ConcurrentHashMap<>();

    private PendingCheckMetrics() {}

    public static void recordProduced(String producer, String kind) {
        increment("p03_pending_check_produced_total|" + safe(producer) + "|" + safe(kind));
    }

    public static void recordLost(String stage, String kind, int count) {
        if (count <= 0) {
            return;
        }
        incrementBy("p03_pending_check_lost_total|" + safe(stage) + "|" + safe(kind), count);
        log.warn("P03 pending check lost stage={} kind={} count={}", stage, kind, count);
    }

    public static void recordGraphMismatch(int count) {
        if (count <= 0) {
            return;
        }
        incrementBy("p03_pending_check_graph_mismatch_total", count);
    }

    public static void recordInvariantFailure() {
        increment("p03_pending_check_invariant_failure_total");
    }

    public static void recordAiCandidateTotal(int count) {
        incrementBy("p03_pending_ai_candidate_total", count);
    }

    public static void recordAiCandidateSuppressed(String reason) {
        increment("p03_pending_ai_candidate_suppressed_total|" + safe(reason));
        increment("p03_pending_check_suppressed_total|" + safe(reason));
    }

    public static void recordPendingSuppressed(String reason) {
        increment("p03_pending_check_suppressed_total|" + safe(reason));
    }

    public static void recordDisplayCount(String kind, String priority) {
        increment("p03_pending_display_count|" + safe(kind) + "|" + safe(priority));
    }

    public static void recordSemanticMerge(String targetCheckId) {
        increment("p03_pending_semantic_merge_total|" + safe(targetCheckId));
    }

    public static void recordCandidateAdmission(String decision, String reason, String topic) {
        increment("p03_candidate_admission_total|" + safe(decision) + "|" + safe(reason) + "|" + safe(topic));
    }

    public static void recordCandidateSuppressed(String reason) {
        increment("p03_candidate_suppressed_total|" + safe(reason));
        recordAiCandidateSuppressed(reason);
    }

    public static void recordCandidateMerged(String targetCheckId) {
        increment("p03_candidate_merged_total|" + safe(targetCheckId));
        recordSemanticMerge(targetCheckId);
    }

    public static void recordPendingGroup(String group) {
        increment("p03_pending_group_total|" + safe(group));
    }

    public static void recordConflictCreated(String field) {
        increment("p03_conflict_created_total|" + safe(field));
    }

    public static void recordConflictRejected(String reason) {
        increment("p03_conflict_rejected_total|" + safe(reason));
    }

    public static void recordClaimSourceReclassified(String from, String to) {
        increment("p03_claim_source_reclassified_total|" + safe(from) + "|" + safe(to));
    }

    public static long getCounter(String name) {
        AtomicLong counter = COUNTERS.get(name);
        return counter == null ? 0L : counter.get();
    }

    private static void increment(String name) {
        incrementBy(name, 1);
    }

    private static void incrementBy(String name, long delta) {
        COUNTERS.computeIfAbsent(name, k -> new AtomicLong()).addAndGet(delta);
    }

    private static String safe(String value) {
        return value == null ? "unknown" : value;
    }
}
