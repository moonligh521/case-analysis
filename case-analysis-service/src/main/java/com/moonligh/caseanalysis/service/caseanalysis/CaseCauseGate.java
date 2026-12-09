package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.infra.causecatalog.CaseCauseCatalog;
import com.moonligh.caseanalysis.infra.causecatalog.CaseCauseEntry;
import com.moonligh.caseanalysis.infra.causecatalog.CaseCauseMatch;
import com.moonligh.caseanalysis.infra.causecatalog.CaseCauseMatcher;
import com.moonligh.caseanalysis.infra.causecatalog.CaseCauseSelector;
import com.moonligh.caseanalysis.infra.causecatalog.CauseFamilyGuard;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 案由闸门：强制落到案由库正式条目；梳理阶段按事实证据纠偏误选。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class CaseCauseGate {

    private final ObjectProvider<CaseCauseCatalog> catalogProvider;
    private final CaseCauseMatcher matcher;
    private final CaseCauseSelector selector;

    /** 兼容旧调用：不做证据覆盖 */
    public CaseOrganizeSnapshot normalize(CaseOrganizeSnapshot snap, boolean strict) {
        return normalize(snap, strict, null, false);
    }

    /**
     * @param evidenceText 案情摘要+事实等证据
     * @param evidenceOverride true 时允许用证据最优覆盖 Agent 误选（runOrganize）；
     *                         false 时信任用户已选的库内 code/id（saveOrganize）
     */
    public CaseOrganizeSnapshot normalize(
            CaseOrganizeSnapshot snap, boolean strict, String evidenceText, boolean evidenceOverride) {
        if (snap == null) {
            return null;
        }
        CaseCauseCatalog catalog = catalogProvider.getIfAvailable();
        if (catalog == null) {
            if (strict) {
                throw new IllegalStateException("案由库未启用，无法校验案由");
            }
            return snap;
        }

        CaseCauseEntry originalPick = resolveExactOrFuzzy(catalog, snap).orElse(null);

        // 保存路径：库内条目只标用户确认，不做证据纠偏
        if (!evidenceOverride) {
            if (originalPick != null) {
                apply(snap, originalPick, "USER_CONFIRMED");
                return snap;
            }
            if (strict) {
                throw new IllegalArgumentException(
                        "案由必须选自案由库（请通过案由查询选择）。当前值：" + snap.getCauseOfAction());
            }
            clearCause(snap);
            return snap;
        }

        // 生成路径：先把过细候选回退到可自动落库的层级，再判一致性。
        // 若直接因层级过细丢弃候选，正确的大类就只能靠全局重选碰运气，可能跨大类跳变。
        CaseCauseEntry agentPick = CaseCauseSelector.capToMaxAutoLevel(originalPick, catalog);
        if (agentPick != null
                && agentPick.levelNo() <= CaseCauseSelector.MAX_AUTO_CAUSE_LEVEL
                && selector.passesConsistency(agentPick, evidenceText)) {
            apply(snap, agentPick, statusFor(originalPick, agentPick));
            return snap;
        }
        Optional<CaseCauseMatch> best = StringUtils.hasText(evidenceText)
                ? selector.selectBest(evidenceText)
                : Optional.empty();
        if (best.isPresent()) {
            CaseCauseEntry chosen = best.get().entry();
            String prepared = CaseCauseSelector.prepareEvidence(evidenceText);
            double agentScore = agentPick == null ? 0 : selector.score(agentPick, prepared);
            if (agentPick != null
                    && CauseFamilyGuard.blocksCorrection(
                            agentPick, agentScore, chosen, best.get().score(), catalog)) {
                log.info(
                        "案由跨大类纠偏被拦下：保留 {}({}, 得分 {})；候选 {}({}, 得分 {}) 未达 {} 倍门槛",
                        agentPick.name(),
                        agentPick.code(),
                        agentScore,
                        chosen.name(),
                        chosen.code(),
                        best.get().score(),
                        CauseFamilyGuard.CROSS_FAMILY_SCORE_RATIO);
                apply(snap, agentPick, "FAMILY_GUARD_KEPT");
                return snap;
            }
            if (originalPick != null && originalPick.id() != chosen.id()) {
                log.info(
                        "案由已按事实纠偏：{} ({}) -> {} ({})",
                        originalPick.name(),
                        originalPick.code(),
                        chosen.name(),
                        chosen.code());
                apply(snap, chosen, "EVIDENCE_CORRECTED");
            } else {
                apply(snap, chosen, "MATCHED");
            }
            return snap;
        }
        CaseCauseEntry ancestor = walkPassingAncestor(catalog, agentPick, evidenceText);
        if (ancestor != null) {
            log.info("案由回退至父案由：{} ({})", ancestor.name(), ancestor.code());
            apply(snap, ancestor, "EVIDENCE_CORRECTED");
            return snap;
        }
        if (strict) {
            throw new IllegalArgumentException(
                    "案由必须选自案由库（请通过案由查询选择）。当前值：" + snap.getCauseOfAction());
        }
        clearCause(snap);
        return snap;
    }

    /** 落库条目与模型原始候选不同即视为纠偏（含仅层级回退的情形） */
    private static String statusFor(CaseCauseEntry originalPick, CaseCauseEntry applied) {
        if (originalPick == null || applied == null) {
            return "MATCHED";
        }
        return originalPick.id() == applied.id() ? "MATCHED" : "EVIDENCE_CORRECTED";
    }

    /** 沿父链上溯，返回第一个通过一致性的祖先；无则 null */
    private CaseCauseEntry walkPassingAncestor(
            CaseCauseCatalog catalog, CaseCauseEntry start, String evidenceText) {
        if (start == null || !StringUtils.hasText(evidenceText)) {
            return null;
        }
        CaseCauseEntry cur = start;
        int guard = 0;
        while (cur != null && cur.parentId() != null && guard++ < 16) {
            CaseCauseEntry parent = catalog.findById(cur.parentId()).orElse(null);
            if (parent == null) {
                return null;
            }
            if (parent.levelNo() > CaseCauseSelector.MAX_AUTO_CAUSE_LEVEL) {
                cur = parent;
                continue;
            }
            if (selector.passesConsistency(parent, evidenceText)) {
                return parent;
            }
            cur = parent;
        }
        return null;
    }

    /** 清空案由字段并标记未匹配 */
    private static void clearCause(CaseOrganizeSnapshot snap) {
        snap.setCauseOfAction(null);
        snap.setCauseCode(null);
        snap.setCauseId(null);
        snap.setCauseFullPath(null);
        snap.setCauseMatchStatus("UNMATCHED");
    }

    private Optional<CaseCauseEntry> resolveExactOrFuzzy(CaseCauseCatalog catalog, CaseOrganizeSnapshot snap) {
        Optional<CaseCauseEntry> byCode = catalog.findByCode(snap.getCauseCode());
        if (byCode.isPresent()) {
            return byCode;
        }
        Optional<CaseCauseEntry> byId = catalog.findById(snap.getCauseId());
        if (byId.isPresent()) {
            return byId;
        }
        Optional<CaseCauseEntry> byName = catalog.findByName(snap.getCauseOfAction());
        if (byName.isPresent()) {
            return byName;
        }
        Optional<CaseCauseMatch> fuzzy = matcher.match(snap.getCauseOfAction(), snap.getFacts());
        if (fuzzy.isPresent() && fuzzy.get().matched()) {
            return Optional.of(fuzzy.get().entry());
        }
        return Optional.empty();
    }

    private static void apply(CaseOrganizeSnapshot snap, CaseCauseEntry e, String status) {
        snap.setCauseOfAction(e.name());
        snap.setCauseCode(e.code());
        snap.setCauseId(e.id());
        snap.setCauseFullPath(e.fullPath());
        snap.setCauseMatchStatus(status);
    }
}
