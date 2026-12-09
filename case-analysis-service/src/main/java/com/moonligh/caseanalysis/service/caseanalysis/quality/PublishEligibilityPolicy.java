package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.AnalysisDeadlineStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeQualityStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ResultTabMeta;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisResultVersionSupport;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 唯一发布决策：guard.passed AND 全部必经节点 FINAL>=85 AND 无 DEGRADED/BLOCKED 成果。
 */
@Component
public class PublishEligibilityPolicy {

    /** 发布必经节点：P01–P11 必须有 FINAL 质量报告。 */
    public static final List<String> REQUIRED_NODES =
            List.of("P01", "P02", "P03", "P04", "P05", "P06", "P07", "P08", "P09", "P10", "P11");

    public record Decision(boolean publishable, String blockedCode, String publishStatus) {}

    public Decision evaluate(
            CaseGuardResult guard,
            List<NodeQualityReport> finalReports,
            AnalysisDeadlineStatus deadlineStatus,
            Map<String, ResultTabMeta> resultMeta) {
        boolean timedOut = deadlineStatus == AnalysisDeadlineStatus.TIMEOUT_300S;
        if (timedOut) {
            return new Decision(false, "BLOCKED_TIMEOUT", "BLOCKED");
        }
        boolean guardOk = guard == null
                || (Boolean.TRUE.equals(guard.getPassed()) && !P11GuardStatus.hasBlock(guard));
        if (!guardOk) {
            return new Decision(false, "BLOCKED_GUARD", "BLOCKED");
        }
        if (hasDegradedOrBlockedTab(resultMeta)) {
            return new Decision(false, "BLOCKED_DEGRADED", "BLOCKED");
        }
        if (!allRequiredFinalPassed(finalReports)) {
            return new Decision(false, "BLOCKED_QUALITY", "BLOCKED");
        }
        return new Decision(true, null, "PUBLISHED");
    }

    public static boolean allRequiredFinalPassed(List<NodeQualityReport> reports) {
        Map<String, NodeQualityReport> byNode = preferFinal(reports);
        for (String node : REQUIRED_NODES) {
            NodeQualityReport r = byNode.get(node);
            if (r == null) {
                return false;
            }
            // 发布模式不允许用 NOT_APPLICABLE / NOT_EVALUATED 跳过必经节点
            if (r.getStatus() == NodeQualityStatus.NOT_APPLICABLE
                    || "NOT_EVALUATED".equalsIgnoreCase(r.getQualityDisposition())
                    || "NOT_EVALUATED".equalsIgnoreCase(r.getEvaluationKind())) {
                return false;
            }
            String exec = r.getExecutionStatus();
            if (StringUtils.hasText(exec) && !"SUCCEEDED".equalsIgnoreCase(exec)) {
                return false;
            }
            if (r.getStatus() != NodeQualityStatus.PASSED || !r.passed()) {
                return false;
            }
        }
        return true;
    }

    /** 同一节点优先取 FINAL 报告。 */
    public static Map<String, NodeQualityReport> preferFinal(List<NodeQualityReport> reports) {
        Map<String, NodeQualityReport> byNode = new LinkedHashMap<>();
        if (reports == null) {
            return byNode;
        }
        for (NodeQualityReport r : reports) {
            if (r == null || !StringUtils.hasText(r.getNodeCode())) {
                continue;
            }
            NodeQualityReport existing = byNode.get(r.getNodeCode());
            if (existing == null) {
                byNode.put(r.getNodeCode(), r);
                continue;
            }
            boolean incomingFinal = FinalNodeQualityReconciler.PHASE_FINAL.equals(r.getPhase());
            boolean existingFinal = FinalNodeQualityReconciler.PHASE_FINAL.equals(existing.getPhase());
            if (incomingFinal && !existingFinal) {
                byNode.put(r.getNodeCode(), r);
            }
        }
        return byNode;
    }

    public static boolean hasDegradedOrBlockedTab(Map<String, ResultTabMeta> meta) {
        if (meta == null || meta.isEmpty()) {
            return false;
        }
        for (ResultTabMeta tab : meta.values()) {
            if (tab == null) {
                continue;
            }
            if (CaseAnalysisResultVersionSupport.BUSINESS_DEGRADED.equalsIgnoreCase(tab.getBusinessStatus())
                    || CaseAnalysisResultVersionSupport.BUSINESS_BLOCKED_EVIDENCE_GAP.equalsIgnoreCase(
                            tab.getBusinessStatus())) {
                return true;
            }
            if ("DEGRADED".equalsIgnoreCase(tab.getOutcome())) {
                return true;
            }
        }
        return false;
    }
}
