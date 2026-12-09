package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

/**
 * 主链质检合并：拒绝空壳整页覆盖；按块非空合并；同步扁平 issues。
 */
@Component
public class GuardResultMerger {

    public static final String CODE_EMPTY_PURIFY_REJECTED = "EMPTY_PURIFY_REJECTED";

    /**
     * @param original 质检前（已 citation 净化）的成果
     * @param guard    模型质检输出（可改写）
     * @return 律师可见最终成果
     */
    public CaseAnalysisResults merge(CaseAnalysisResults original, CaseGuardResult guard) {
        return merge(original, guard, false);
    }

    public CaseAnalysisResults merge(
            CaseAnalysisResults original, CaseGuardResult guard, boolean immutableProjection) {
        if (original == null) {
            original = new CaseAnalysisResults();
        }
        if (guard == null) {
            return original;
        }
        ensureIssueList(guard);
        promoteBlockStrings(guard);

        CaseAnalysisResults purified = guard.getPurifiedResults();
        if (immutableProjection && purified != null) {
            guard.setPurifiedResults(null);
            addIssue(
                    guard,
                    "PROJECTION_OVERRIDE_REJECTED",
                    "WARN",
                    "results",
                    "P11 purifiedResults 不得覆盖当前 IssueConclusion 确定性投影");
            P11GuardStatus.apply(guard);
            return original;
        }
        if (purified == null) {
            P11GuardStatus.apply(guard);
            return original;
        }

        if (hasSubstance(original) && !hasSubstance(purified)) {
            guard.setPurifiedResults(null);
            trimIssuesAfterEmptyReject(guard);
            addIssue(
                    guard,
                    CODE_EMPTY_PURIFY_REJECTED,
                    "WARN",
                    null,
                    "质检返回空成果已被拒绝，已保留原生成结果");
            P11GuardStatus.apply(guard);
            return original;
        }

        CaseAnalysisResults merged = mergeBlocks(original, purified);
        guard.setPurifiedResults(merged);
        P11GuardStatus.apply(guard);
        return merged;
    }

    private static void promoteBlockStrings(CaseGuardResult guard) {
        if (guard.getIssues() == null) {
            return;
        }
        for (String raw : List.copyOf(guard.getIssues())) {
            if (!StringUtils.hasText(raw)) {
                continue;
            }
            if (!raw.trim().matches("(?i)^BLOCK[：:].*")) {
                continue;
            }
            boolean exists = guard.getIssueItems().stream()
                    .anyMatch(i -> i != null && raw.trim().equals(i.getMessage()));
            if (!exists) {
                CaseGuardIssue issue = new CaseGuardIssue("QC_ISSUE", "BLOCK", null, raw.trim());
                guard.getIssueItems().add(issue);
            }
        }
    }

    static CaseAnalysisResults mergeBlocks(CaseAnalysisResults original, CaseAnalysisResults purified) {
        CaseAnalysisResults out = new CaseAnalysisResults();
        out.setLawApply(blockOr(original.getLawApply(), purified.getLawApply(), GuardResultMerger::lawApplyHasSubstance));
        out.setOpinion(blockOr(original.getOpinion(), purified.getOpinion(), GuardResultMerger::opinionHasSubstance));
        out.setEvidence(blockOr(original.getEvidence(), purified.getEvidence(), GuardResultMerger::evidenceHasSubstance));
        out.setJudgment(blockOr(original.getJudgment(), purified.getJudgment(), GuardResultMerger::judgmentHasSubstance));
        out.setExtend(blockOr(original.getExtend(), purified.getExtend(), GuardResultMerger::extendHasSubstance));
        return out;
    }

    private static <T> T blockOr(T original, T purified, java.util.function.Predicate<T> hasSubstance) {
        if (purified != null && hasSubstance.test(purified)) {
            return purified;
        }
        return original;
    }

    public static boolean hasSubstance(CaseAnalysisResults r) {
        if (r == null) {
            return false;
        }
        return lawApplyHasSubstance(r.getLawApply())
                || opinionHasSubstance(r.getOpinion())
                || evidenceHasSubstance(r.getEvidence())
                || judgmentHasSubstance(r.getJudgment())
                || extendHasSubstance(r.getExtend());
    }

    private static boolean lawApplyHasSubstance(CaseAnalysisResults.LawApplyBlock b) {
        if (b == null) {
            return false;
        }
        return !CollectionUtils.isEmpty(b.getStatutes())
                || !CollectionUtils.isEmpty(b.getCases())
                || StringUtils.hasText(b.getEmptyHint());
    }

    private static boolean opinionHasSubstance(CaseAnalysisResults.OpinionBlock b) {
        if (b == null) {
            return false;
        }
        return StringUtils.hasText(b.getTitle()) || !CollectionUtils.isEmpty(b.getSections());
    }

    private static boolean evidenceHasSubstance(CaseAnalysisResults.EvidenceBlock b) {
        if (b == null) {
            return false;
        }
        return !CollectionUtils.isEmpty(b.getExisting()) || !CollectionUtils.isEmpty(b.getToCollect());
    }

    private static boolean judgmentHasSubstance(CaseAnalysisResults.JudgmentBlock b) {
        if (b == null) {
            return false;
        }
        if (!CollectionUtils.isEmpty(b.getSimilarCases())) {
            return true;
        }
        if (!CollectionUtils.isEmpty(b.getSupportingFactors())
                || !CollectionUtils.isEmpty(b.getUnfavorableFactors())) {
            return true;
        }
        // 默认空态文案不算实质内容，避免空壳质检被当成「有成果」
        String note = b.getNote();
        if (!StringUtils.hasText(note)) {
            return false;
        }
        String trimmed = note.trim();
        return !"暂无统计口径".equals(trimmed) && !"暂无数据".equals(trimmed);
    }

    private static boolean extendHasSubstance(CaseAnalysisResults.ExtendBlock b) {
        if (b == null) {
            return false;
        }
        return !CollectionUtils.isEmpty(b.getItems()) || !CollectionUtils.isEmpty(b.getQuestions());
    }

    private static void trimIssuesAfterEmptyReject(CaseGuardResult guard) {
        ensureIssueList(guard);
        List<CaseGuardIssue> kept = new ArrayList<>();
        for (CaseGuardIssue i : guard.getIssueItems()) {
            if (i == null || !StringUtils.hasText(i.getMessage())) {
                continue;
            }
            String m = i.getMessage();
            // 针对空改写稿的 body/content 不一致类告警无意义
            if (m.contains("section body") || (m.contains("content") && m.contains("不一致"))) {
                continue;
            }
            if (m.contains("引用未核验已删除") && m.contains("仍含")) {
                continue;
            }
            kept.add(i);
        }
        guard.setIssueItems(kept);
        List<String> flat = new ArrayList<>();
        for (CaseGuardIssue i : kept) {
            if (StringUtils.hasText(i.getMessage()) && !flat.contains(i.getMessage())) {
                flat.add(i.getMessage());
            }
        }
        guard.setIssues(flat);
    }

    private static void ensureIssueList(CaseGuardResult guard) {
        if (guard.getIssues() == null) {
            guard.setIssues(new ArrayList<>());
        } else {
            guard.setIssues(new ArrayList<>(guard.getIssues()));
        }
        if (guard.getIssueItems() == null) {
            guard.setIssueItems(new ArrayList<>());
        } else {
            guard.setIssueItems(new ArrayList<>(guard.getIssueItems()));
        }
    }

    private static void addIssue(CaseGuardResult guard, String code, String severity, String fieldPath, String message) {
        ensureIssueList(guard);
        guard.getIssueItems().add(new CaseGuardIssue(code, severity, fieldPath, message));
        if (StringUtils.hasText(message) && !guard.getIssues().contains(message)) {
            guard.getIssues().add(message);
        }
    }

    private static void refreshStatus(CaseGuardResult guard) {
        P11GuardStatus.apply(guard);
    }
}
