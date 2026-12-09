package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.AnalysisDeadlineStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeQualityStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisNodeRunSupport;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import com.moonligh.caseanalysis.service.caseanalysis.slo.AnalysisRunBudget;
import com.moonligh.caseanalysis.service.caseanalysis.slo.AnalysisRunBudgetFactory;
import org.springframework.util.StringUtils;

/**
 * Commit G 编排接线辅助：P02 后启动全局预算、绑定上下文、OBSERVE/BLOCK 质量门禁。
 * <p>{@code enforcement-mode} 默认 OBSERVE；BLOCK 仅在 soak 验证一周后按案由启用。
 */
public final class QualitySloBridge {

    public static final String BLOCKED_TIMEOUT = "BLOCKED_TIMEOUT";
    public static final String BLOCKED_QUALITY = "BLOCKED_QUALITY";

    private QualitySloBridge() {}

    /** P02 成功后启动预算；P01 不得调用。键使用 sessionId。 */
    public static AnalysisRunBudget startBudgetAfterP02(
            AnalysisRunBudgetFactory factory, CaseAnalysisSessionDocument doc) {
        if (factory == null || doc == null || !StringUtils.hasText(doc.getSessionId())) {
            return null;
        }
        AnalysisRunBudget budget = factory.startIfAbsent(doc.getSessionId());
        if (doc.getAnalysisBudgetStartedAtMs() == null) {
            doc.setAnalysisBudgetStartedAtMs(budget.startedAtMs());
        }
        return budget;
    }

    public static AnalysisRunBudget resolveBudget(
            AnalysisRunBudgetFactory factory, CaseAnalysisSessionDocument doc) {
        if (doc == null || !StringUtils.hasText(doc.getSessionId())) {
            return null;
        }
        if (factory != null) {
            var existing = factory.find(doc.getSessionId());
            if (existing.isPresent()) {
                return existing.get();
            }
            if (doc.getAnalysisBudgetStartedAtMs() != null) {
                return factory.restoreIfAbsent(doc.getSessionId(), doc.getAnalysisBudgetStartedAtMs());
            }
            return null;
        }
        if (doc.getAnalysisBudgetStartedAtMs() != null) {
            return new AnalysisRunBudget(doc.getSessionId(), doc.getAnalysisBudgetStartedAtMs());
        }
        return null;
    }

    public static void bindToContext(
            CaseAnalysisContext ctx, AnalysisRunBudget budget, String stepRunId) {
        if (ctx == null) {
            return;
        }
        ctx.setAnalysisRunBudget(budget);
        if (budget != null && ctx.getDoc() != null && StringUtils.hasText(stepRunId)) {
            CaseAnalysisNodeRunSupport.bindBudget(ctx.getDoc(), stepRunId, budget);
        }
    }

    /**
     * OBSERVE：只记录，不中断。
     * BLOCK：质量未通过则抛错，阻止依赖节点启动（调用方仍应保证最终跑 P11）。
     */
    public static void requireQuality(
            QualityEnforcementProperties props,
            NodeQualityReport report,
            String nodeCode) {
        if (props == null || props.mode() != QualityEnforcementMode.BLOCK) {
            return;
        }
        if (report != null && report.passed()) {
            return;
        }
        throw new IllegalStateException(
                BLOCKED_QUALITY + ": node=" + nodeCode + " quality gate failed");
    }

    /** 从会话 nodeRuns 读取最近一次节点质量是否通过；BLOCK 下无报告视为失败。 */
    public static void requireLatestNodeQuality(
            QualityEnforcementProperties props,
            CaseAnalysisSessionDocument doc,
            String nodeCode) {
        if (props == null || props.mode() != QualityEnforcementMode.BLOCK) {
            return;
        }
        NodeQualityStatus status = latestQualityStatus(doc, nodeCode);
        if (status == NodeQualityStatus.PASSED) {
            return;
        }
        if (status == null) {
            throw new IllegalStateException(
                    BLOCKED_QUALITY + ": node=" + nodeCode + " status=MISSING_QUALITY_REPORT");
        }
        throw new IllegalStateException(
                BLOCKED_QUALITY + ": node=" + nodeCode + " status=" + status);
    }

    public static NodeQualityStatus latestQualityStatus(CaseAnalysisSessionDocument doc, String nodeCode) {
        if (doc == null || doc.getNodeRuns() == null || !StringUtils.hasText(nodeCode)) {
            return null;
        }
        NodeQualityStatus found = null;
        for (NodeRunRecord run : doc.getNodeRuns()) {
            if (run == null || !nodeCode.equals(run.getPromptNode())) {
                continue;
            }
            found = null;
            if (StringUtils.hasText(run.getQualityStatus())) {
                try {
                    found = NodeQualityStatus.valueOf(run.getQualityStatus());
                } catch (IllegalArgumentException ignored) {
                    // keep scanning
                }
            }
        }
        return found;
    }

    /** TIMEOUT_300S 时标记不可发布；仍由调用方继续跑 P11 收口。 */
    public static void applyTimeoutIfNeeded(CaseAnalysisSessionDocument doc, AnalysisRunBudget budget) {
        if (doc == null || budget == null) {
            return;
        }
        if (budget.status() == AnalysisDeadlineStatus.TIMEOUT_300S) {
            doc.setBlockedCode(BLOCKED_TIMEOUT);
            doc.setPublishable(false);
        }
    }
}
