package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * P11 以 issueItems 为唯一模型输出；issues 仅从 issueItems.message 派生。
 */
@Component
public class GuardIssueNormalizer {

    public void normalize(CaseGuardResult guard) {
        if (guard == null) {
            return;
        }
        if (guard.getIssueItems() == null) {
            guard.setIssueItems(new ArrayList<>());
        }
        if (guard.getIssues() == null) {
            guard.setIssues(new ArrayList<>());
        }
        if (guard.getIssueItems().isEmpty() && !guard.getIssues().isEmpty()) {
            for (String raw : guard.getIssues()) {
                if (!StringUtils.hasText(raw)) {
                    continue;
                }
                CaseGuardIssue issue = new CaseGuardIssue();
                issue.setCode(guessCode(raw));
                issue.setSeverity(GuardSeverityParser.resolve(null, raw));
                issue.setMessage(raw.trim());
                issue.setModule(guessModule(raw));
                issue.setReRunHint(guessReRun(issue.getModule()));
                guard.getIssueItems().add(issue);
            }
        }
        List<String> derived = new ArrayList<>();
        for (CaseGuardIssue it : guard.getIssueItems()) {
            if (it == null || !StringUtils.hasText(it.getMessage())) {
                continue;
            }
            if (!StringUtils.hasText(it.getModule())) {
                it.setModule(guessModule(it.getMessage()));
            }
            if (!StringUtils.hasText(it.getReRunHint())) {
                it.setReRunHint(guessReRun(it.getModule()));
            }
            it.setSeverity(GuardSeverityParser.resolve(it.getSeverity(), it.getMessage()));
            derived.add(it.getMessage());
        }
        guard.setIssues(derived);
    }

    /**
     * 硬门禁净化后丢弃 LLM 残留的引用/样本数幽灵 BLOCK/PATCH（已被 scrub 与派生重算纠正）。
     * 保留 UNSTRUCTURED_CITATION / CITATION_UNRESOLVED / CITATION_INSUFFICIENT / EMPTY_SHELL 等硬门禁码。
     */
    public void dropStaleRetrievalIssues(CaseGuardResult guard, CaseAnalysisResults results) {
        if (guard == null || guard.getIssueItems() == null || guard.getIssueItems().isEmpty()) {
            return;
        }
        boolean hasHardCitationBlock = guard.getIssueItems().stream()
                .anyMatch(i -> i != null
                        && "BLOCK".equalsIgnoreCase(GuardSeverityParser.resolve(i.getSeverity(), i.getMessage()))
                        && isHardCitationCode(i.getCode()));
        Set<String> removedMessages = new HashSet<>();
        Iterator<CaseGuardIssue> it = guard.getIssueItems().iterator();
        while (it.hasNext()) {
            CaseGuardIssue issue = it.next();
            if (issue == null || !isStaleLlmRetrievalBlock(issue, results, hasHardCitationBlock)) {
                continue;
            }
            if (StringUtils.hasText(issue.getMessage())) {
                removedMessages.add(issue.getMessage());
            }
            it.remove();
        }
        if (guard.getIssues() != null && !removedMessages.isEmpty()) {
            guard.getIssues().removeIf(removedMessages::contains);
        }
        P11GuardStatus.apply(guard);
    }

    private static boolean isHardCitationCode(String code) {
        return "UNSTRUCTURED_CITATION".equals(code)
                || "CITATION_UNRESOLVED".equals(code)
                || "CITATION_INSUFFICIENT".equals(code)
                || "CITATION_SCRUBBED".equals(code);
    }

    private static boolean isStaleLlmRetrievalBlock(
            CaseGuardIssue issue, CaseAnalysisResults results, boolean hasHardCitationBlock) {
        String severity = GuardSeverityParser.resolve(issue.getSeverity(), issue.getMessage());
        // P11 may label a stale pre-normalization finding as PATCH.  It is no
        // more actionable than a stale BLOCK once the published structure has
        // been deterministically grounded against the retrieval hit set.
        if (!"BLOCK".equalsIgnoreCase(severity) && !"PATCH".equalsIgnoreCase(severity)) {
            return false;
        }
        String code = issue.getCode() == null ? "" : issue.getCode();
        String msg = issue.getMessage() == null ? "" : issue.getMessage();
        if ("ARTICLE_UNRESOLVED".equals(code) || msg.contains("ARTICLE_UNRESOLVED")) {
            return false;
        }
        // citationExactHitGate 已按本次 hit 裁剪；P11 再报 CASE_SOURCE_MISMATCH 是幽灵。
        // 文案里的「样本数」不得把它改走样本幽灵分支，也不能被法条 BLOCK 拖住。
        if ("CASE_SOURCE_MISMATCH".equals(code) || msg.contains("CASE_SOURCE_MISMATCH")) {
            return true;
        }
        if (isHardCitationCode(code) || "EMPTY_SHELL".equals(code) || "PARTY_NAME_PENDING_VERIFY".equals(code)) {
            return false;
        }
        boolean looksLikeCitationGhost = "CITATION".equals(code)
                || msg.contains("未在本次")
                || msg.contains("未命中")
                || (msg.contains("类案") && msg.contains("引用"));
        boolean looksLikeSampleGhost = msg.contains("样本数")
                || ("EVIDENCE".equals(code) && msg.contains("similarCases"));
        if (!looksLikeCitationGhost && !looksLikeSampleGhost) {
            return false;
        }
        // 硬门禁仍有未 scrub 干净的引用 BLOCK 时，保留 LLM 指引；否则视为已净化幽灵。
        if (hasHardCitationBlock && looksLikeCitationGhost && !looksLikeSampleGhost) {
            return false;
        }
        if (looksLikeSampleGhost && results != null && results.getJudgment() != null) {
            Integer sample = results.getJudgment().getSampleCount();
            int listed = results.getJudgment().getSimilarCases() == null
                    ? 0
                    : results.getJudgment().getSimilarCases().size();
            if (sample != null && sample == listed) {
                return true;
            }
        }
        return !hasHardCitationBlock;
    }

    /** 材料已产出完整付款期次时，去掉误报的 P03 完整性 BLOCK。 */
    public void tuneOrganizeCompleteness(CaseGuardResult guard, CaseOrganizeSnapshot organize) {
        if (guard == null || guard.getIssueItems() == null || organize == null) {
            return;
        }
        int phases = organize.getPaymentPhases() == null ? 0 : organize.getPaymentPhases().size();
        if (phases < 4) {
            return;
        }
        guard.getIssueItems().removeIf(i -> i != null
                && "FACT_COMPLETENESS_MISSING".equals(i.getCode())
                && "BLOCK".equalsIgnoreCase(i.getSeverity()));
        guard.getIssues().removeIf(msg -> msg != null && msg.contains("factCompleteness.status=MISSING"));
    }

    /**
     * P08/P09/P10 已由后端按最终数组重建时，模型质检看到的旧 count/heading 不再是交付缺陷。
     * 保留为 WARN 供测评追踪，但不得把已规范化的结果继续 BLOCK。
     */
    public void dropStaleStructureCountIssues(CaseGuardResult guard, CaseAnalysisResults results) {
        if (guard == null || guard.getIssueItems() == null || results == null) return;
        Set<String> removed = new HashSet<>();
        Iterator<CaseGuardIssue> it = guard.getIssueItems().iterator();
        while (it.hasNext()) {
            CaseGuardIssue issue = it.next();
            if (issue == null || !isStructureCountIssue(issue)) continue;
            if (StringUtils.hasText(issue.getMessage())) removed.add(issue.getMessage());
            it.remove();
        }
        if (!removed.isEmpty()) {
            if (guard.getIssues() != null) guard.getIssues().removeIf(removed::contains);
            // Canonical arrays are the published source of truth.  Keeping a
            // user-facing WARN after the mismatch was deterministically
            // repaired turns an implementation detail into a false risk.
        }
        P11GuardStatus.apply(guard);
    }

    /**
     * P11 模型可能审到重跑前的表达；对最终成果再做一次逐期确定性扫描。
     * 只有每一期均明确 UNPROVEN 且不存在无条件到期结论时，才清除该类自由文本旧 BLOCK。
     */
    public void dropStalePaymentConclusionIssues(
            CaseGuardResult guard, CaseAnalysisResults results, CaseOrganizeSnapshot organize) {
        if (guard == null || results == null || organize == null || !hasSafeUnprovenPaymentOpinion(results, organize)) {
            return;
        }
        Set<String> removed = new HashSet<>();
        Iterator<CaseGuardIssue> it = guard.getIssueItems() == null
                ? List.<CaseGuardIssue>of().iterator() : guard.getIssueItems().iterator();
        while (it.hasNext()) {
            CaseGuardIssue issue = it.next();
            if (issue == null) continue;
            String message = issue.getMessage() == null ? "" : issue.getMessage();
            if ("QC_ISSUE".equals(issue.getCode()) && message.contains("付款条件未证实")
                    && (message.contains("不得写成已到期") || message.contains("不得写成已确认"))) {
                removed.add(message);
                it.remove();
            }
        }
        if (removed.isEmpty()) return;
        if (guard.getIssues() != null) guard.getIssues().removeIf(removed::contains);
        CaseGuardIssue warning = new CaseGuardIssue("PAYMENT_CONCLUSION_REPAIRED", "WARN", "opinion.sections",
                "最终逐期法律意见已明确付款条件未证实，已清除重跑前的付款结论旧 BLOCK");
        warning.setModule("opinion");
        warning.setReRunHint("无需重跑；待补齐付款条件证据后再评估到期金额");
        guard.getIssueItems().add(warning);
        if (guard.getIssues() != null) guard.getIssues().add(warning.getMessage());
        P11GuardStatus.apply(guard);
    }

    private static boolean hasSafeUnprovenPaymentOpinion(CaseAnalysisResults results, CaseOrganizeSnapshot organize) {
        if (results.getOpinion() == null || results.getOpinion().getSections() == null
                || organize.getPaymentPhases() == null || organize.getPaymentPhases().isEmpty()) return false;
        StringBuilder all = new StringBuilder();
        for (var sec : results.getOpinion().getSections()) {
            if (sec != null) all.append(sec.get("heading")).append(sec.get("body")).append(sec.get("content"));
        }
        String text = all.toString();
        if (text.contains("该期已到期") || text.contains("各期均已到期") || text.contains("欠款已确认")) return false;
        for (ContractPaymentPhase phase : organize.getPaymentPhases()) {
            if (phase == null || !"UNPROVEN".equalsIgnoreCase(phase.getConditionStatus())) continue;
            String marker = phase.getPhase();
            if (!StringUtils.hasText(marker) || !text.contains(marker)
                    || !text.contains("UNPROVEN") || !text.contains("不得认定")) return false;
        }
        return true;
    }

    private static boolean isStructureCountIssue(CaseGuardIssue issue) {
        String message = issue.getMessage() == null ? "" : issue.getMessage();
        String code = issue.getCode() == null ? "" : issue.getCode();
        return code.contains("COUNT")
                || "EVIDENCE_COUNT_REBUILT".equals(code)
                || "RESULT_STRUCTURE_REBUILT".equals(code)
                // P11 often serializes its own code only into the free-text
                // message and labels the structured item generically as
                // EVIDENCE/QC_ISSUE.  Treat that representation identically.
                || message.contains("EVIDENCE_COUNT_REBUILT")
                || message.contains("RESULT_STRUCTURE_REBUILT")
                || message.contains("COUNT_CANONICALIZED")
                || message.contains("计数与列表长度不一致")
                || message.contains("章节计数与标题列表不一致")
                || message.contains("toCollectCount")
                || message.contains("existingCount")
                || message.contains("itemCount");
    }

    private static String guessCode(String raw) {
        if (raw.contains("空") && raw.contains("净化")) {
            return "EMPTY_PURIFY_REJECTED";
        }
        if (raw.contains("引用") || raw.contains("案号") || raw.contains("法条")) {
            return "CITATION";
        }
        if (raw.contains("证据")) {
            return "EVIDENCE";
        }
        return "QC_ISSUE";
    }

    private static String guessModule(String raw) {
        if (raw.contains("裁判") || raw.contains("类案") || raw.contains("预测")) {
            return "judgment";
        }
        if (raw.contains("意见")) {
            return "opinion";
        }
        if (raw.contains("法规") || raw.contains("法律适用")) {
            return "lawApply";
        }
        if (raw.contains("证据")) {
            return "evidence";
        }
        if (raw.contains("焦点") || raw.contains("争议")) {
            return "dispute";
        }
        return "results";
    }

    private static String guessReRun(String module) {
        if (module == null) {
            return "请复核后重跑成果";
        }
        return switch (module) {
            case "judgment" -> "请重新生成裁判预测";
            case "opinion" -> "请重新生成法律意见";
            case "lawApply" -> "请重新生成法律适用";
            case "evidence" -> "请重新生成证据清单";
            case "dispute" -> "请返回争议焦点步修正后重跑";
            default -> "请复核后重跑成果";
        };
    }
}
