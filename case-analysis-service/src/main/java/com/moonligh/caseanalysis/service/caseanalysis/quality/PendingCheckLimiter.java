package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

/**
 * 展示/下游待核上限：确定性优先，冲突仅可解释；完整度最多 3；AI 最多 2；总数硬上限 10。
 */
@Slf4j
public final class PendingCheckLimiter {

    private static final int MAX_TOTAL = 10;
    private static final int MAX_AI = 2;
    private static final int MAX_COMPLETENESS = 3;
    private static final Map<String, Integer> PRIORITY_RANK = Map.of("P0", 0, "P1", 1, "P2", 2);

    private PendingCheckLimiter() {}

    public static void limitForDisplayAndDownstream(CaseOrganizeSnapshot snapshot) {
        if (snapshot == null || snapshot.getPendingCheckItems() == null) {
            return;
        }
        snapshot.setPendingCheckItems(limit(snapshot.getPendingCheckItems()));
    }

    /** 对任意待核列表做展示/下游限流，返回新列表。 */
    public static List<PendingCheck> limit(List<PendingCheck> source) {
        if (source == null || source.isEmpty()) {
            return source == null ? List.of() : source;
        }
        List<PendingCheck> ledgerGaps = new ArrayList<>();
        List<PendingCheck> scenarioGaps = new ArrayList<>();
        List<PendingCheck> conflicts = new ArrayList<>();
        List<PendingCheck> completeness = new ArrayList<>();
        List<PendingCheck> ai = new ArrayList<>();
        List<PendingCheck> others = new ArrayList<>();
        List<String> suppressedAudit = new ArrayList<>();

        for (PendingCheck item : source) {
            if (item == null) {
                continue;
            }
            String kind = item.getKind() == null ? "" : item.getKind();
            String checkId = item.getCheckId() == null ? "" : item.getCheckId();
            if ("CONFLICT".equals(kind)) {
                if (isExplainableConflict(item)) {
                    conflicts.add(item);
                } else {
                    suppressedAudit.add(item.getMessage());
                    PendingCheckMetrics.recordPendingSuppressed("conflict_unexplainable");
                    PendingCheckMetrics.recordConflictRejected("missing_anchors_or_field");
                }
            } else if ("AI_CANDIDATE".equals(kind)) {
                ai.add(item);
            } else if ("COMPLETENESS".equals(item.getCategory())
                    || checkId.startsWith(PendingCheckIds.COMPLETENESS_PREFIX)) {
                completeness.add(item);
            } else if (checkId.startsWith(PendingCheckIds.SCENARIO_PREFIX)
                    || "SCENARIO".equals(item.getCategory())) {
                scenarioGaps.add(item);
            } else if ("DETERMINISTIC_GAP".equals(kind)) {
                ledgerGaps.add(item);
            } else {
                others.add(item);
            }
        }

        completeness = dedupeCompletenessByTopic(completeness, suppressedAudit);
        completeness.sort(byPriority());
        if (completeness.size() > MAX_COMPLETENESS) {
            for (int i = MAX_COMPLETENESS; i < completeness.size(); i++) {
                suppressedAudit.add(completeness.get(i).getMessage());
                PendingCheckMetrics.recordPendingSuppressed("completeness_limit");
            }
            completeness = new ArrayList<>(completeness.subList(0, MAX_COMPLETENESS));
        }
        ai.sort(byPriority());
        if (ai.size() > MAX_AI) {
            for (int i = MAX_AI; i < ai.size(); i++) {
                suppressedAudit.add(ai.get(i).getMessage());
                PendingCheckMetrics.recordPendingSuppressed("ai_limit");
            }
            ai = new ArrayList<>(ai.subList(0, MAX_AI));
        }

        ledgerGaps.sort(byPriority());
        scenarioGaps.sort(byPriority());
        conflicts.sort(byPriority());
        others.sort(byPriority());

        List<PendingCheck> limited = new ArrayList<>();
        appendUntilCap(limited, ledgerGaps, suppressedAudit, "total_limit_ledger");
        appendUntilCap(limited, conflicts, suppressedAudit, "total_limit_conflict");
        appendUntilCap(limited, scenarioGaps, suppressedAudit, "total_limit_scenario");
        appendUntilCap(limited, completeness, suppressedAudit, "total_limit_completeness");
        appendUntilCap(limited, ai, suppressedAudit, "total_limit_ai");
        appendUntilCap(limited, others, suppressedAudit, "total_limit_other");

        for (PendingCheck item : limited) {
            PendingCheckMetrics.recordDisplayCount(item.getKind(), item.getPriority());
        }
        if (!suppressedAudit.isEmpty()) {
            log.info("P03 pending limiter suppressedCount={} kept={} sample={}",
                    suppressedAudit.size(),
                    limited.size(),
                    suppressedAudit.stream().limit(3).toList());
        }
        return limited;
    }

    private static void appendUntilCap(
            List<PendingCheck> limited,
            List<PendingCheck> candidates,
            List<String> suppressedAudit,
            String reason) {
        for (PendingCheck item : candidates) {
            if (limited.size() >= MAX_TOTAL) {
                suppressedAudit.add(item.getMessage());
                PendingCheckMetrics.recordPendingSuppressed(reason);
            } else {
                limited.add(item);
            }
        }
    }

    private static Comparator<PendingCheck> byPriority() {
        return Comparator.comparingInt((PendingCheck p) ->
                PRIORITY_RANK.getOrDefault(p.getPriority() == null ? "P2" : p.getPriority().toUpperCase(Locale.ROOT), 2));
    }

    private static boolean isExplainableConflict(PendingCheck item) {
        return item.getAnchors() != null
                && item.getAnchors().size() >= 2
                && StringUtils.hasText(item.getConflictField())
                && StringUtils.hasText(item.getLeftValue())
                && StringUtils.hasText(item.getRightValue());
    }

    private static List<PendingCheck> dedupeCompletenessByTopic(
            List<PendingCheck> completeness, List<String> suppressedAudit) {
        Map<String, PendingCheck> byTopic = new LinkedHashMap<>();
        for (PendingCheck item : completeness) {
            String topic = StringUtils.hasText(item.getSemanticTopic())
                    ? item.getSemanticTopic()
                    : (item.getCheckId() == null ? item.getMessage() : item.getCheckId());
            topic = topic.toUpperCase(Locale.ROOT);
            PendingCheck existing = byTopic.get(topic);
            if (existing == null) {
                byTopic.put(topic, item);
                continue;
            }
            if (StringUtils.hasText(item.getImpact()) && StringUtils.hasText(existing.getImpact())
                    && !existing.getImpact().contains(item.getImpact())) {
                existing.setImpact(existing.getImpact() + "；" + item.getImpact());
            }
            if (item.getCandidateTexts() != null) {
                if (existing.getCandidateTexts() == null) {
                    existing.setCandidateTexts(new ArrayList<>());
                }
                existing.getCandidateTexts().addAll(item.getCandidateTexts());
            }
            suppressedAudit.add(item.getMessage());
            PendingCheckMetrics.recordPendingSuppressed("completeness_topic_dup");
        }
        return new ArrayList<>(byTopic.values());
    }
}
