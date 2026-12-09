package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CriticalDefectCode;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeQualityStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CriticalDefect;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisQualityReportRepository;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisNodeRunSupport;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * P11 终检：按 GuardIssue + LOCAL 质量回写各节点 FINAL，消除「LOCAL 100 + guard BLOCK」假通过。
 */
@Component
@RequiredArgsConstructor
public class FinalNodeQualityReconciler {

    public static final String PHASE_LOCAL = "LOCAL";
    public static final String PHASE_FINAL = "FINAL";

    private static final List<String> REQUIRED =
            List.of("P01", "P02", "P03", "P04", "P05", "P06", "P07", "P08", "P09", "P10", "P11");

    private final CaseAnalysisQualityReportRepository qualityReportRepository;
    private final RepairTargetResolver repairTargetResolver;

    public List<NodeQualityReport> reconcile(
            CaseAnalysisSessionDocument doc, CaseGuardResult guard, String analysisRunId) {
        boolean diagnosticOnly = isDiagnosticSession(doc);
        Map<String, NodeQualityReport> finals = new LinkedHashMap<>();
        if (guard != null && guard.getIssueItems() != null) {
            for (CaseGuardIssue issue : guard.getIssueItems()) {
                if (issue == null) {
                    continue;
                }
                String severity = GuardSeverityParser.resolve(issue.getSeverity(), issue.getMessage());
                // BLOCK：回写 FINAL 失败。PARTY_NAME_PENDING_VERIFY 是 WARN，不得封顶已通过节点。
                boolean forceFail = "BLOCK".equalsIgnoreCase(severity);
                if (!forceFail) {
                    continue;
                }
                String node = repairTargetResolver.resolvePrimaryNode(issue);
                if (!StringUtils.hasText(node)) {
                    continue;
                }
                NodeQualityReport report = finals.computeIfAbsent(node, n -> diagnosticOnly
                        ? NodeQualityReports.notEvaluated(n, "前置准入未通过，不生成伪分")
                        : failedExecutedShell(n));
                if (!"NOT_EVALUATED".equalsIgnoreCase(report.getQualityDisposition())) {
                    List<CriticalDefect> defects = new ArrayList<>(
                            report.getCriticalDefects() == null ? List.of() : report.getCriticalDefects());
                    defects.add(CriticalDefect.builder()
                            .code(mapDefectCode(issue.getCode()))
                            .severity("CRITICAL")
                            .fieldPath(issue.getFieldPath())
                            .message(issue.getMessage())
                            .sourceRefs(List.of())
                            .reRunHint(issue.getReRunHint())
                            .build());
                    report.setCriticalDefects(defects);
                }
                if (!"NOT_EVALUATED".equalsIgnoreCase(report.getQualityDisposition())) {
                    report.setScore(Math.min(report.getScore() <= 0 ? 84 : report.getScore(), 84));
                    report.setScoreCap(84);
                    report.setQualityDisposition("FAILED_REDLINE");
                    report.setStatus(NodeQualityStatus.FAILED);
                }
                report.setPhase(PHASE_FINAL);
                report.setEvaluatedAt(Instant.now());
            }
        }
        // 所有必经节点：LOCAL 提升为 FINAL；缺 LOCAL：诊断模式 NOT_EVALUATED，交付模式 MISSING 失败
        for (String node : REQUIRED) {
            if (finals.containsKey(node)) {
                continue;
            }
            NodeQualityReport local = findLatestLocal(analysisRunId, node);
            if (local == null && doc != null) {
                local = findLocalHintFromDoc(doc, node);
            }
            if (local != null) {
                NodeQualityReport copy = copyAsFinal(local);
                if (!local.passed() || local.getStatus() == NodeQualityStatus.FAILED) {
                    if (!"NOT_EVALUATED".equalsIgnoreCase(copy.getQualityDisposition())) {
                        copy.setScore(Math.min(copy.getScore(), 84));
                        copy.setStatus(NodeQualityStatus.FAILED);
                        if (copy.getScoreCap() == null && copy.getRawScore() != null && copy.getRawScore() > 84) {
                            copy.setScoreCap(84);
                            copy.setQualityDisposition("FAILED_REDLINE");
                        }
                    }
                }
                finals.put(node, copy);
            } else if (diagnosticOnly && !"P01".equals(node) && !"P02".equals(node) && !"P03".equals(node)) {
                finals.put(node, NodeQualityReports.notEvaluated(node, "P03 admission not ready / pipeline diagnostic"));
            } else if (diagnosticOnly) {
                // P01–P03 在诊断会话仍可能有 LOCAL；若仍缺则 NOT_EVALUATED 而非伪84
                finals.put(node, NodeQualityReports.notEvaluated(node, "诊断会话缺少 " + node + " LOCAL"));
            } else {
                finals.put(node, missingQualityShell(node));
            }
        }
        // 任一必经 FINAL 失败（已评估） → P11 FINAL 也必须 <85；未评估不计失败分
        boolean anyFailed = finals.values().stream()
                .anyMatch(r -> r != null
                        && !"P11".equals(r.getNodeCode())
                        && !"NOT_EVALUATED".equalsIgnoreCase(r.getQualityDisposition())
                        && !r.passed());
        if (anyFailed && !diagnosticOnly) {
            NodeQualityReport p11 = finals.computeIfAbsent("P11", this::failedExecutedShell);
            p11.setScore(Math.min(p11.getScore() <= 0 ? 70 : p11.getScore(), 70));
            p11.setStatus(NodeQualityStatus.FAILED);
            p11.setQualityDisposition("FAILED_SCORE");
            p11.setPhase(PHASE_FINAL);
            List<CriticalDefect> defects = new ArrayList<>(
                    p11.getCriticalDefects() == null ? List.of() : p11.getCriticalDefects());
            defects.add(CriticalDefect.builder()
                    .code(CriticalDefectCode.RESULT_TAB_FAILED)
                    .severity("CRITICAL")
                    .fieldPath("P11")
                    .message("上游节点 final quality <85，P11 不得放行")
                    .sourceRefs(List.of())
                    .reRunHint("修复上游质量缺陷后重跑 P11")
                    .build());
            p11.setCriticalDefects(defects);
        }

        List<NodeQualityReport> out = new ArrayList<>(finals.values());
        for (NodeQualityReport report : out) {
            qualityReportRepository.insert(report, analysisRunId, finalStepKey(analysisRunId, report.getNodeCode()));
            if (doc != null) {
                CaseAnalysisNodeRunSupport.recordFinalQualityHint(doc, report);
            }
        }
        return out;
    }

    private static boolean isDiagnosticSession(CaseAnalysisSessionDocument doc) {
        if (doc == null) {
            return false;
        }
        if ("EVIDENCE_DIAGNOSTIC".equalsIgnoreCase(doc.getPipelineMode())) {
            return true;
        }
        String terminal = doc.getTerminalStatus();
        return "MANUAL_VERIFY_REQUIRED".equals(terminal)
                || "EVIDENCE_REQUIRED".equals(terminal)
                || "QUALITY_REPAIR_REQUIRED".equals(terminal);
    }

    private NodeQualityReport failedExecutedShell(String node) {
        return NodeQualityReport.builder()
                .nodeCode(node)
                .score(0)
                .rawScore(0)
                .scoreCap(84)
                .qualityDisposition("FAILED_REDLINE")
                .evaluationKind("DELIVERY")
                .executionStatus("FAILED_TECHNICAL")
                .status(NodeQualityStatus.FAILED)
                .phase(PHASE_FINAL)
                .criticalDefects(new ArrayList<>())
                .dimensions(List.of())
                .ruleVersion(NodeQualityReports.RULE_VERSION)
                .evaluatorVersion(NodeQualityReports.EVALUATOR_VERSION)
                .evaluatedAt(Instant.now())
                .build();
    }

    /**
     * 将未达 85 的 FINAL 报告转为 guard BLOCK，使 guard.passed=false。
     */
    public void applyQualityFailuresToGuard(CaseGuardResult guard, List<NodeQualityReport> finals) {
        if (guard == null || finals == null) {
            return;
        }
        for (NodeQualityReport r : finals) {
            if (r == null || !StringUtils.hasText(r.getNodeCode())) {
                continue;
            }
            if (r.getStatus() == NodeQualityStatus.NOT_APPLICABLE
                    || "NOT_EVALUATED".equalsIgnoreCase(r.getQualityDisposition())
                    || "NOT_EVALUATED".equalsIgnoreCase(r.getEvaluationKind())
                    || r.passed()) {
                continue;
            }
            if (alreadyHasQualityBlock(guard, r.getNodeCode())) {
                continue;
            }
            P11GuardStatus.addBlock(
                    guard,
                    "BLOCKED_QUALITY",
                    r.getNodeCode(),
                    r.getNodeCode(),
                    r.getNodeCode() + " final quality=" + r.getScore() + " <85，不得发布",
                    "补齐 " + r.getNodeCode() + " 质量缺陷后重评");
        }
        P11GuardStatus.apply(guard);
    }

    private static boolean alreadyHasQualityBlock(CaseGuardResult guard, String node) {
        if (guard.getIssueItems() == null) {
            return false;
        }
        for (CaseGuardIssue i : guard.getIssueItems()) {
            if (i == null) {
                continue;
            }
            if ("BLOCKED_QUALITY".equals(i.getCode())
                    && (node.equals(i.getFieldPath()) || node.equals(i.getModule()))) {
                return true;
            }
        }
        return false;
    }

    private NodeQualityReport failedShell(String node) {
        // 不再写伪 84：缺报告用 NOT_EVALUATED；有真实失败分时由调用方覆盖 score
        return NodeQualityReports.notEvaluated(node, node + " 无可用成果质量报告");
    }

    private NodeQualityReport missingQualityShell(String node) {
        NodeQualityReport missing = NodeQualityReport.builder()
                .nodeCode(node)
                .score(0)
                .rawScore(null)
                .scoreCap(null)
                .qualityDisposition("FAILED_SCORE")
                .evaluationKind("DELIVERY")
                .executionStatus("FAILED_TECHNICAL")
                .status(NodeQualityStatus.FAILED)
                .phase(PHASE_FINAL)
                .criticalDefects(new ArrayList<>())
                .dimensions(List.of())
                .ruleVersion(NodeQualityReports.RULE_VERSION)
                .evaluatorVersion(NodeQualityReports.EVALUATOR_VERSION)
                .evaluatedAt(Instant.now())
                .build();
        missing.setCriticalDefects(new ArrayList<>(List.of(CriticalDefect.builder()
                .code(CriticalDefectCode.MISSING_QUALITY_REPORT)
                .severity("CRITICAL")
                .fieldPath(node)
                .message(node + " 缺少 LOCAL/FINAL 质量报告，不得发布")
                .sourceRefs(List.of())
                .reRunHint("重跑 " + node + " 并确保质量接线生效")
                .build())));
        return missing;
    }

    private NodeQualityReport findLatestLocal(String runId, String nodeCode) {
        if (!StringUtils.hasText(runId) || !StringUtils.hasText(nodeCode)) {
            return null;
        }
        List<NodeQualityReport> list = qualityReportRepository.findByRunId(runId);
        NodeQualityReport latest = null;
        for (NodeQualityReport r : list) {
            if (r == null || !nodeCode.equals(r.getNodeCode())) {
                continue;
            }
            if (PHASE_FINAL.equals(r.getPhase())) {
                continue;
            }
            latest = r;
        }
        return latest;
    }

    private static NodeQualityReport findLocalHintFromDoc(CaseAnalysisSessionDocument doc, String node) {
        if (doc.getNodeRuns() == null) {
            return null;
        }
        for (int i = doc.getNodeRuns().size() - 1; i >= 0; i--) {
            var run = doc.getNodeRuns().get(i);
            if (run == null || !node.equals(run.getPromptNode())) {
                continue;
            }
            if (run.getMeta() != null && run.getMeta().get("quality") instanceof NodeQualityReport report) {
                return report;
            }
            if (run.getQualityScore() == null && run.getQualityStatus() == null) {
                continue;
            }
            NodeQualityStatus status;
            try {
                status = run.getQualityStatus() == null
                        ? NodeQualityStatus.FAILED
                        : NodeQualityStatus.valueOf(run.getQualityStatus());
            } catch (IllegalArgumentException ex) {
                status = NodeQualityStatus.FAILED;
            }
            return NodeQualityReport.builder()
                    .nodeCode(node)
                    .score(run.getQualityScore() == null ? 0 : run.getQualityScore())
                    .status(status)
                    .phase(PHASE_LOCAL)
                    .criticalDefects(List.of())
                    .evaluatedAt(Instant.now())
                    .build();
        }
        return null;
    }

    private static NodeQualityReport copyAsFinal(NodeQualityReport local) {
        return NodeQualityReport.builder()
                .nodeCode(local.getNodeCode())
                .score(local.getScore())
                .rawScore(local.getRawScore())
                .scoreCap(local.getScoreCap())
                .qualityDisposition(local.getQualityDisposition())
                .evaluationKind(local.getEvaluationKind())
                .notEvaluatedReason(local.getNotEvaluatedReason())
                .executionStatus(local.getExecutionStatus() == null ? "SUCCEEDED" : local.getExecutionStatus())
                .status(local.getStatus())
                .phase(PHASE_FINAL)
                .dimensions(local.getDimensions())
                .criticalDefects(local.getCriticalDefects())
                .ruleVersion(local.getRuleVersion())
                .evaluatorVersion(local.getEvaluatorVersion())
                .inputRevision(local.getInputRevision())
                .outputDigest(local.getOutputDigest())
                .evaluatedAt(Instant.now())
                .build();
    }

    private static String finalStepKey(String runId, String node) {
        return (runId == null ? "run" : runId) + ":FINAL:" + node;
    }

    private static CriticalDefectCode mapDefectCode(String code) {
        if (code == null) {
            return CriticalDefectCode.RESULT_TAB_FAILED;
        }
        return switch (code) {
            case "PAYMENT_CONDITION_UNPROVEN" -> CriticalDefectCode.PAYMENT_CONDITION_OVERSTATED;
            case "PARTY_NAME_PENDING_VERIFY", "PARTY_POLLUTION" -> CriticalDefectCode.PARTY_POLLUTION;
            case "CITATION_UNRESOLVED", "SNAPSHOT_REFERENCE_UNRESOLVED", "BLOCKED_QUALITY" ->
                    CriticalDefectCode.RESULT_TAB_FAILED;
            default -> CriticalDefectCode.RESULT_TAB_FAILED;
        };
    }
}
