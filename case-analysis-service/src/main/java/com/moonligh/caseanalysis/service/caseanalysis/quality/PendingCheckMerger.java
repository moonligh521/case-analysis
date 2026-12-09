package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceAnchor;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

/** 待核项唯一合并器：以 checkId 去重，合并锚点与付款期，生成旧字段投影。 */
@Slf4j
public final class PendingCheckMerger {

    private static final Set<String> TERMINAL_STATUSES = Set.of("CONFIRMED", "REJECTED", "SUPERSEDED");
    private static final Map<String, Integer> PRIORITY_RANK = Map.of("P0", 0, "P1", 1, "P2", 2);

    private PendingCheckMerger() {}

    @SafeVarargs
    public static List<PendingCheck> merge(List<PendingCheck>... groups) {
        Map<String, PendingCheck> merged = new LinkedHashMap<>();
        if (groups == null) {
            return List.of();
        }
        for (List<PendingCheck> group : groups) {
            if (group == null) {
                continue;
            }
            for (PendingCheck incoming : group) {
                if (incoming == null || !StringUtils.hasText(incoming.getCheckId())) {
                    continue;
                }
                PendingCheck existing = merged.get(incoming.getCheckId());
                if (existing == null) {
                    merged.put(incoming.getCheckId(), copy(incoming));
                    continue;
                }
                mergeInto(existing, incoming);
            }
        }
        return new ArrayList<>(merged.values());
    }

    public static List<String> toLegacyDisplay(List<PendingCheck> items) {
        List<String> out = new ArrayList<>();
        if (items == null) {
            return out;
        }
        for (PendingCheck item : items) {
            if (item == null || !StringUtils.hasText(item.getMessage())) {
                continue;
            }
            if ("CONFIRMED".equals(item.getStatus()) || "REJECTED".equals(item.getStatus())) {
                continue;
            }
            String prefix = legacyPrefix(item);
            String line = prefix + item.getMessage().trim();
            if (StringUtils.hasText(item.getImpact()) && !line.contains(item.getImpact())) {
                line = line + "：" + item.getImpact().trim();
            }
            out.add(line);
        }
        return out;
    }

    public static void normalizeSnapshot(CaseOrganizeSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        migrateLegacyIfNeeded(snapshot);
        List<PendingCheck> merged = merge(snapshot.getPendingCheckItems());
        snapshot.setPendingCheckItems(merged);
        snapshot.setPendingChecks(toLegacyDisplay(merged));
    }

    public static void migrateLegacyIfNeeded(CaseOrganizeSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        boolean hasStructured = snapshot.getPendingCheckItems() != null && !snapshot.getPendingCheckItems().isEmpty();
        if (hasStructured) {
            return;
        }
        if (snapshot.getPendingChecks() == null || snapshot.getPendingChecks().isEmpty()) {
            return;
        }
        List<PendingCheck> migrated = new ArrayList<>();
        for (String legacy : snapshot.getPendingChecks()) {
            PendingCheck item = PendingCheckFactory.fromLegacyString(legacy, "LEGACY_MIGRATION");
            if (item != null) {
                migrated.add(item);
            }
        }
        snapshot.setPendingCheckItems(migrated);
    }

    public static List<String> checkIds(List<PendingCheck> items) {
        if (items == null) {
            return List.of();
        }
        return items.stream()
                .filter(i -> i != null && StringUtils.hasText(i.getCheckId()))
                .map(PendingCheck::getCheckId)
                .toList();
    }

    public static void logMergeStage(
            String stage, String sessionId, String organizeMode, List<PendingCheck> before, List<PendingCheck> after) {
        Set<String> beforeIds = new LinkedHashSet<>(checkIds(before));
        Set<String> afterIds = new LinkedHashSet<>(checkIds(after));
        Set<String> added = new LinkedHashSet<>(afterIds);
        added.removeAll(beforeIds);
        Set<String> removed = new LinkedHashSet<>(beforeIds);
        removed.removeAll(afterIds);
        log.info(
                "P03 pendingCheck stage={} sessionId={} organizeMode={} checkIdsBefore={} checkIdsAfter={} addedIds={} removedIds={}",
                stage,
                sessionId,
                organizeMode,
                beforeIds,
                afterIds,
                added,
                removed);
    }

    private static void mergeInto(PendingCheck target, PendingCheck incoming) {
        if (!TERMINAL_STATUSES.contains(target.getStatus())) {
            if (TERMINAL_STATUSES.contains(incoming.getStatus())) {
                target.setStatus(incoming.getStatus());
            } else if ("PENDING".equals(incoming.getStatus())) {
                target.setStatus("PENDING");
            }
        }
        target.setPriority(higherPriority(target.getPriority(), incoming.getPriority()));
        if ("DETERMINISTIC_GAP".equals(incoming.getKind())) {
            target.setKind("DETERMINISTIC_GAP");
        }
        if (StringUtils.hasText(incoming.getMessage()) && isDeterministic(incoming)) {
            target.setMessage(incoming.getMessage());
        }
        if (StringUtils.hasText(incoming.getImpact())) {
            target.setImpact(incoming.getImpact());
        }
        if (StringUtils.hasText(incoming.getCategory())) {
            target.setCategory(incoming.getCategory());
        }
        if (StringUtils.hasText(incoming.getProducer())) {
            target.setProducer(incoming.getProducer());
        }
        if (StringUtils.hasText(incoming.getSemanticTopic()) && !StringUtils.hasText(target.getSemanticTopic())) {
            target.setSemanticTopic(incoming.getSemanticTopic());
        }
        if (StringUtils.hasText(incoming.getConflictField()) && !StringUtils.hasText(target.getConflictField())) {
            target.setConflictField(incoming.getConflictField());
            target.setLeftValue(incoming.getLeftValue());
            target.setRightValue(incoming.getRightValue());
        }
        if (StringUtils.hasText(incoming.getResolvedBy())) {
            target.setResolvedBy(incoming.getResolvedBy());
            target.setResolvedAt(incoming.getResolvedAt());
            target.setResolutionNote(incoming.getResolutionNote());
        }
        mergeCandidateTexts(target, incoming.getCandidateTexts());
        mergeAnchors(target, incoming.getAnchors());
        mergePhaseIds(target, incoming.getPaymentPhaseIds());
    }

    private static void mergeCandidateTexts(PendingCheck target, List<String> incoming) {
        if (incoming == null || incoming.isEmpty()) {
            return;
        }
        LinkedHashSet<String> texts = new LinkedHashSet<>();
        if (target.getCandidateTexts() != null) {
            texts.addAll(target.getCandidateTexts());
        }
        texts.addAll(incoming);
        target.setCandidateTexts(new ArrayList<>(texts));
    }

    private static boolean isDeterministic(PendingCheck item) {
        return "DETERMINISTIC_GAP".equals(item.getKind());
    }

    private static String higherPriority(String a, String b) {
        int rankA = PRIORITY_RANK.getOrDefault(a == null ? "P2" : a.toUpperCase(Locale.ROOT), 2);
        int rankB = PRIORITY_RANK.getOrDefault(b == null ? "P2" : b.toUpperCase(Locale.ROOT), 2);
        return rankA <= rankB ? (a == null ? "P2" : a) : (b == null ? "P2" : b);
    }

    private static void mergeAnchors(PendingCheck target, List<EvidenceAnchor> incoming) {
        if (incoming == null || incoming.isEmpty()) {
            return;
        }
        Map<String, EvidenceAnchor> seen = new LinkedHashMap<>();
        for (EvidenceAnchor anchor : target.getAnchors()) {
            seen.put(anchorKey(anchor), anchor);
        }
        for (EvidenceAnchor anchor : incoming) {
            seen.putIfAbsent(anchorKey(anchor), anchor);
        }
        target.setAnchors(new ArrayList<>(seen.values()));
    }

    private static void mergePhaseIds(PendingCheck target, List<String> incoming) {
        if (incoming == null || incoming.isEmpty()) {
            return;
        }
        LinkedHashSet<String> ids = new LinkedHashSet<>(target.getPaymentPhaseIds());
        ids.addAll(incoming);
        target.setPaymentPhaseIds(new ArrayList<>(ids));
    }

    private static String anchorKey(EvidenceAnchor anchor) {
        if (anchor == null) {
            return "";
        }
        return String.valueOf(anchor.getFileName()) + "|"
                + String.valueOf(anchor.getPageFrom()) + "|"
                + String.valueOf(anchor.getFactId());
    }

    private static PendingCheck copy(PendingCheck source) {
        PendingCheck copy = new PendingCheck();
        copy.setCheckId(source.getCheckId());
        copy.setKind(source.getKind());
        copy.setPriority(source.getPriority());
        copy.setStatus(source.getStatus());
        copy.setMessage(source.getMessage());
        copy.setImpact(source.getImpact());
        copy.setCategory(source.getCategory());
        copy.setProducer(source.getProducer());
        copy.setUserActionRequired(source.getUserActionRequired());
        copy.setSemanticTopic(source.getSemanticTopic());
        copy.setConflictField(source.getConflictField());
        copy.setLeftValue(source.getLeftValue());
        copy.setRightValue(source.getRightValue());
        copy.setResolvedBy(source.getResolvedBy());
        copy.setResolvedAt(source.getResolvedAt());
        copy.setResolutionNote(source.getResolutionNote());
        if (source.getCandidateTexts() != null) {
            copy.getCandidateTexts().addAll(source.getCandidateTexts());
        }
        if (source.getPaymentPhaseIds() != null) {
            copy.getPaymentPhaseIds().addAll(source.getPaymentPhaseIds());
        }
        if (source.getAnchors() != null) {
            copy.getAnchors().addAll(source.getAnchors());
        }
        return copy;
    }

    private static String legacyPrefix(PendingCheck item) {
        String kindLabel = switch (item.getKind() == null ? "" : item.getKind()) {
            case "DETERMINISTIC_GAP" -> "待补证";
            case "AI_CANDIDATE" -> "AI归纳";
            case "CONFLICT" -> "冲突待核";
            default -> "待核";
        };
        String priority = item.getPriority() == null ? "P1" : item.getPriority();
        return "[" + kindLabel + "][" + priority + "] ";
    }
}
