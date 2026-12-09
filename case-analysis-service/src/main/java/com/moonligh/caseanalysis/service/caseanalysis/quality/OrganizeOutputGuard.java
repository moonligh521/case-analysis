package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.springframework.util.StringUtils;

/**
 * P03 落库前：事实/请求须含正文；确定事实须锚定材料或用户录入；
 * pendingCheckItems 保留确定性缺口，并合并 AI 归纳候选。
 */
public final class OrganizeOutputGuard {

    static final String EMPTY_ORGANIZE_MSG = "内容生成失败，为保证您的使用体验，请您提供更详细的案情。";

    private OrganizeOutputGuard() {}

    public static void apply(CaseOrganizeSnapshot snap) {
        if (snap == null) {
            throw new IllegalStateException(EMPTY_ORGANIZE_MSG);
        }
        PendingCheckMerger.migrateLegacyIfNeeded(snap);
        List<PendingCheck> before = snap.getPendingCheckItems() == null
                ? List.of() : new ArrayList<>(snap.getPendingCheckItems());
        DivertedFacts diverted = divertUnanchoredFacts(snap.getFacts());
        snap.setFacts(diverted.facts());
        List<PendingCheck> merged = PendingCheckMerger.merge(before, diverted.aiPendingCandidates());
        snap.setPendingCheckItems(merged);
        PendingCheckMerger.normalizeSnapshot(snap);
        snap.setClaims(normalizePlainLines(snap.getClaims()));
        if (snap.getFacts().isEmpty()) {
            throw new IllegalStateException(EMPTY_ORGANIZE_MSG);
        }
        if (snap.getClaims().isEmpty()) {
            addGapOnce(snap, "诉讼请求", "请求范围未明确，后续争点与检索结论仅供初步评估。");
        }
        boolean hasParty = hasAnyParty(snap);
        if (!hasParty) {
            if ("DEGRADED_EVIDENCE_GAP".equals(snap.getOrganizeMode())) {
                addGapOnce(snap, "当事人", "模型叙述超时，请律师核对并补充原告/被告名称。");
            } else {
                throw new IllegalStateException(EMPTY_ORGANIZE_MSG);
            }
        }
        if (!StringUtils.hasText(snap.getCauseOfAction())) {
            throw new IllegalStateException(EMPTY_ORGANIZE_MSG);
        }
        PendingCheckMerger.logMergeStage("OrganizeOutputGuard", null, snap.getOrganizeMode(), before, snap.getPendingCheckItems());
    }

    private static boolean hasAnyParty(CaseOrganizeSnapshot snap) {
        return hasName(snap.getPlaintiffs()) || hasName(snap.getDefendants()) || hasName(snap.getThirdParties());
    }

    private static boolean hasName(List<String> names) {
        if (names == null) {
            return false;
        }
        for (String n : names) {
            if (StringUtils.hasText(n)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 确定事实须锚定材料或用户录入；纯 AI/法条/案例归纳迁入 pendingCheckItems（AI 候选）。
     * 不覆盖已有确定性缺口（待补/待核）。
     */
    static DivertedFacts divertUnanchoredFacts(List<String> rawFacts) {
        List<String> facts = new ArrayList<>();
        List<PendingCheck> aiPending = new ArrayList<>();
        LinkedHashSet<String> seenBodies = new LinkedHashSet<>();
        if (rawFacts != null) {
            for (String line : rawFacts) {
                if (!StringUtils.hasText(line)) {
                    continue;
                }
                String tagged = EvidenceSourceTagger.ensureTagged(line.trim());
                String body = EvidenceSourceTagger.stripTechnicalPrefixes(tagged);
                if (!StringUtils.hasText(body)) {
                    continue;
                }
                if (isLegacyConflictOrGapLine(body) || isLegacyConflictOrGapLine(tagged)) {
                    continue;
                }
                if (EvidenceSourceTagger.isAnchoredFact(tagged)) {
                    facts.add(tagged);
                } else if (!seenBodies.contains(body)) {
                    seenBodies.add(body);
                    aiPending.add(PendingCheckFactory.aiCandidate(body));
                }
            }
        }
        return new DivertedFacts(facts, aiPending);
    }

    private static boolean isLegacyConflictOrGapLine(String t) {
        if (!StringUtils.hasText(t)) {
            return false;
        }
        String s = t.trim();
        if (s.startsWith("待补：") || s.startsWith("待核：") || s.startsWith("[AI归纳，待核]")) {
            return false;
        }
        return s.startsWith("冲突与待核")
                || s.startsWith("冲突信息")
                || s.startsWith("待核事项")
                || s.startsWith("OCR")
                || s.startsWith("缺附件")
                || s.contains("冲突与待核");
    }

    record DivertedFacts(List<String> facts, List<PendingCheck> aiPendingCandidates) {}

    /** 仅返回锚定后的 facts（测试兼容）。 */
    static List<String> normalizeTaggedLines(List<String> raw) {
        return divertUnanchoredFacts(raw).facts();
    }

    static List<String> normalizePlainLines(List<String> raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) {
            return out;
        }
        for (String line : raw) {
            if (StringUtils.hasText(line)) {
                out.add(line.trim());
            }
        }
        return out;
    }

    public static void addPendingOnce(CaseOrganizeSnapshot snap, PendingCheck item) {
        if (snap == null || item == null) {
            return;
        }
        List<PendingCheck> pending = PendingCheckMerger.merge(snap.getPendingCheckItems(), List.of(item));
        snap.setPendingCheckItems(pending);
        PendingCheckMerger.normalizeSnapshot(snap);
    }

    public static void addPendingOnce(CaseOrganizeSnapshot snap, String message) {
        PendingCheck item = PendingCheckFactory.fromLegacyString(message, "OrganizeOutputGuard");
        if (item != null) {
            addPendingOnce(snap, item);
        }
    }

    public static void addGapOnce(CaseOrganizeSnapshot snap, String item, String impact) {
        List<Map<String, Object>> gaps = snap.getGaps() == null ? new ArrayList<>() : new ArrayList<>(snap.getGaps());
        boolean exists = gaps.stream().anyMatch(g -> g != null && item.equals(String.valueOf(g.get("item"))));
        if (!exists) {
            Map<String, Object> gap = new LinkedHashMap<>();
            gap.put("item", item);
            gap.put("impact", impact);
            gaps.add(gap);
        }
        snap.setGaps(gaps);
    }
}
