package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.AnalysisDeadlineStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CriticalDefectCode;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeQualityStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CriticalDefect;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ResultTabMeta;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisQualityReportRepository;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisResultVersionSupport;
import com.moonligh.caseanalysis.service.caseanalysis.quality.p11.DeterministicP11Audit;
import com.moonligh.caseanalysis.service.caseanalysis.quality.p11.P11ValidationContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 同步确定性安全门入口：固定 §9.1 调用顺序；具体 gate 链仍可由 ResultComposite 注入执行。
 */
@Component
public class P11SafetyGate {

    public static final String MODE = "SAFETY_GATE";

    private static final List<String> SCORED_NODES =
            List.of("P01", "P02", "P03", "P04", "P05", "P06", "P07", "P08", "P09", "P10");

    private final P11SafetyProperties properties;
    private final CaseAnalysisQualityReportRepository qualityReportRepository;
    private final P11UpstreamRepairPolicy repairPolicy;
    private final PublishEligibilityPolicy publishEligibilityPolicy;
    private final DeterministicP11Audit deterministicAudit;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.infra.caseanalysis.execution.NodeObservationPublisher observationPublisher;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.analysis.execution.P11QualityFindingAdapter qualityFindingAdapter;

    public P11SafetyGate(
            P11SafetyProperties properties,
            CaseAnalysisQualityReportRepository qualityReportRepository,
            P11UpstreamRepairPolicy repairPolicy,
            PublishEligibilityPolicy publishEligibilityPolicy) {
        this(properties, qualityReportRepository, repairPolicy, publishEligibilityPolicy,
                DeterministicP11Audit.standard());
    }

    @org.springframework.beans.factory.annotation.Autowired
    public P11SafetyGate(
            P11SafetyProperties properties,
            CaseAnalysisQualityReportRepository qualityReportRepository,
            P11UpstreamRepairPolicy repairPolicy,
            PublishEligibilityPolicy publishEligibilityPolicy,
            DeterministicP11Audit deterministicAudit) {
        this.properties = properties;
        this.qualityReportRepository = qualityReportRepository;
        this.repairPolicy = repairPolicy;
        this.publishEligibilityPolicy = publishEligibilityPolicy;
        this.deterministicAudit = deterministicAudit;
    }

    public void setQualityFindingAdapter(
            com.moonligh.caseanalysis.analysis.execution.P11QualityFindingAdapter qualityFindingAdapter) {
        this.qualityFindingAdapter = qualityFindingAdapter;
    }

    public boolean useSafetyGateOnly() {
        return properties.isSafetyGateEnabled() && properties.isBlockModelAuditOnCriticalPath();
    }

    public CaseGuardResult seed() {
        CaseGuardResult guard = new CaseGuardResult();
        guard.setIssueItems(new ArrayList<>());
        guard.setIssues(new ArrayList<>());
        guard.setPassed(true);
        return guard;
    }

    public CaseGuardResult applyDeterministicAudit(
            CaseAnalysisSessionDocument doc, CaseGuardResult modelAudit) {
        return applySupportContracts(doc, deterministicAudit.apply(P11ValidationContext.from(doc), modelAudit));
    }

    public CaseGuardResult applyDeterministicAudit(
            CaseAnalysisSessionDocument doc,
            com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults results,
            Map<String, ResultTabMeta> resultMeta,
            CaseGuardResult modelAudit) {
        return applySupportContracts(
                doc, deterministicAudit.apply(P11ValidationContext.from(doc, results, resultMeta), modelAudit));
    }

    CaseGuardResult applySupportContracts(CaseAnalysisSessionDocument doc, CaseGuardResult guard) {
        if (!properties.isClaimContractEnforce() || guard == null || doc == null) {
            return guard;
        }
        List<com.moonligh.caseanalysis.domain.caseanalysis.support.FactCoverageItem> coverage =
                doc.getFactCoverageReport() == null ? List.of() : doc.getFactCoverageReport().items();
        for (var item : coverage) {
            if (item != null && item.state()
                    == com.moonligh.caseanalysis.domain.caseanalysis.support.EvidenceState.CONFLICTED) {
                P11GuardStatus.addBlock(
                        guard,
                        CriticalDefectCode.FACT_CONFLICT_UNRESOLVED.name(),
                        "factCoverageReport",
                        "organize",
                        "事实冲突未裁决，不能发布",
                        "先裁决冲突事实");
            }
        }
        List<com.moonligh.caseanalysis.domain.caseanalysis.support.ClaimSupportContract> contracts =
                doc.getClaimSupportContracts();
        if (contracts != null) {
            com.moonligh.caseanalysis.service.caseanalysis.support.ClaimSupportContractValidator validator =
                    new com.moonligh.caseanalysis.service.caseanalysis.support.ClaimSupportContractValidator();
            com.moonligh.caseanalysis.service.caseanalysis.support.AuthorityTemporalValidator temporal =
                    new com.moonligh.caseanalysis.service.caseanalysis.support.AuthorityTemporalValidator();
            for (var contract : contracts) {
                var checked = validator.evaluate(contract, coverage);
                for (String code : checked.codes()) {
                    P11GuardStatus.addBlock(
                            guard,
                            code,
                            "claimSupportContracts",
                            "opinion",
                            "命题契约未通过：" + code,
                            "补齐确认事实、法源或回应反向依据");
                }
                if (checked.contract().certainty()
                        == com.moonligh.caseanalysis.domain.caseanalysis.support.ClaimCertainty.DETERMINATE) {
                    boolean timeUnresolved = false;
                    for (var edge : checked.contract().authorityEdges()) {
                        var ref = findAuthority(doc, edge.authorityId());
                        java.time.LocalDate at = checked.contract().applicabilityAt() == null
                                ? null
                                : java.time.LocalDate.ofInstant(
                                        checked.contract().applicabilityAt(), java.time.ZoneOffset.UTC);
                        var result = temporal.validate(
                                ref == null ? null : ref.getEffectiveFrom(),
                                ref == null ? null : ref.getEffectiveTo(),
                                at);
                        if (result
                                != com.moonligh.caseanalysis.service.caseanalysis.support.AuthorityTemporalValidator.Result.VALID) {
                            timeUnresolved = true;
                        }
                    }
                    if (timeUnresolved) {
                        P11GuardStatus.addBlock(
                                guard,
                                CriticalDefectCode.AUTHORITY_TIME_UNRESOLVED.name(),
                                "claimSupportContracts",
                                "opinion",
                                "关键命题法源时效未确认",
                                "核验法源有效期后重跑 P05");
                    }
                }
            }
        }
        P11GuardStatus.apply(guard);
        return guard;
    }

    private static com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef findAuthority(
            CaseAnalysisSessionDocument doc, String id) {
        if (doc.getAuthorityRefs() == null || id == null) {
            return null;
        }
        for (var ref : doc.getAuthorityRefs()) {
            if (ref != null && (id.equals(ref.getRetrievalHitId()) || id.equals(ref.getAuthorityId()))) {
                return ref;
            }
        }
        return null;
    }

    /** §9.1-1：读取质量报告，优先 FINAL。 */
    public List<NodeQualityReport> readUpstreamReports(CaseAnalysisSessionDocument doc) {
        Map<String, NodeQualityReport> byNode = new LinkedHashMap<>();
        List<String> runIds = new ArrayList<>();
        if (doc != null && StringUtils.hasText(doc.getRetrievalRunId())) {
            runIds.add(doc.getRetrievalRunId());
        }
        if (doc != null && StringUtils.hasText(doc.getSessionId()) && !runIds.contains(doc.getSessionId())) {
            runIds.add(doc.getSessionId());
        }
        if (qualityReportRepository != null) {
            for (String runId : runIds) {
                for (NodeQualityReport r : qualityReportRepository.findByRunId(runId)) {
                    if (r == null || !StringUtils.hasText(r.getNodeCode())) {
                        continue;
                    }
                    if (!SCORED_NODES.contains(r.getNodeCode()) && !"P11".equals(r.getNodeCode())) {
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
            }
        }
        if (doc != null && doc.getNodeRuns() != null) {
            for (NodeRunRecord run : doc.getNodeRuns()) {
                if (run == null || !StringUtils.hasText(run.getPromptNode())) {
                    continue;
                }
                if (!SCORED_NODES.contains(run.getPromptNode()) && !"P11".equals(run.getPromptNode())) {
                    continue;
                }
                NodeQualityReport fromRun = reportFromNodeRun(run);
                if (fromRun != null) {
                    byNode.putIfAbsent(run.getPromptNode(), fromRun);
                }
            }
        }
        List<NodeQualityReport> out = new ArrayList<>();
        for (String node : SCORED_NODES) {
            if (byNode.containsKey(node)) {
                out.add(byNode.get(node));
            }
        }
        if (byNode.containsKey("P11")) {
            out.add(byNode.get("P11"));
        }
        return out;
    }

    public void mergeFailedResultTabStatuses(CaseGuardResult guard, Map<String, ResultTabMeta> meta) {
        if (guard == null || meta == null || meta.isEmpty()) {
            return;
        }
        CaseAnalysisResultVersionSupport.applyGuardTabOutcomes(meta, guard);
        for (Map.Entry<String, ResultTabMeta> e : meta.entrySet()) {
            ResultTabMeta tab = e.getValue();
            if (tab == null) {
                continue;
            }
            String status = tab.getStatus();
            if (CaseAnalysisResultVersionSupport.STATUS_FAILED.equals(status)
                    || CaseAnalysisResultVersionSupport.STATUS_FAILED_TECHNICAL.equals(status)) {
                P11GuardStatus.addBlock(
                        guard,
                        CriticalDefectCode.RESULT_TAB_FAILED.name(),
                        e.getKey(),
                        moduleOfTab(e.getKey()),
                        StringUtils.hasText(tab.getErrorMessage()) ? tab.getErrorMessage() : "成果 Tab 失败",
                        "仅重跑失败 Tab");
            }
            if (CaseAnalysisResultVersionSupport.STATUS_BLOCKED.equals(status)
                    && StringUtils.hasText(tab.getErrorMessage())
                    && tab.getErrorMessage().toUpperCase().contains("SHELL")) {
                P11GuardStatus.addBlock(
                        guard,
                        CriticalDefectCode.RESULT_SHELL_OUTPUT.name(),
                        e.getKey(),
                        moduleOfTab(e.getKey()),
                        tab.getErrorMessage(),
                        "仅重跑受影响 Tab");
            }
            if (CaseAnalysisResultVersionSupport.BUSINESS_DEGRADED.equalsIgnoreCase(tab.getBusinessStatus())
                    || "DEGRADED".equalsIgnoreCase(tab.getOutcome())) {
                String node = switch (e.getKey()) {
                    case "judgment" -> "P06";
                    case "lawApply", "law" -> "P07";
                    case "opinion" -> "P08";
                    case "evidence" -> "P09";
                    case "extend" -> "P10";
                    default -> e.getKey();
                };
                P11GuardStatus.addBlock(
                        guard,
                        "BLOCKED_DEGRADED",
                        e.getKey(),
                        moduleOfTab(e.getKey()),
                        node + " 为 DEGRADED（规则兜底），不得作为完整成果发布",
                        "补证或重跑 " + node);
            }
        }
        P11GuardStatus.apply(guard);
    }

    /**
     * §9.1-5/6：根据缺陷创建修复计划，并经 {@link PublishEligibilityPolicy} 计算 publishable。
     */
    public PublishOutcome finalizePublish(
            CaseAnalysisSessionDocument doc,
            List<NodeQualityReport> reports,
            AnalysisDeadlineStatus deadlineStatus,
            CaseGuardResult guard) {
        return finalizePublish(doc, reports, deadlineStatus, guard, doc == null ? null : doc.getResultsMeta());
    }

    public PublishOutcome finalizePublish(
            CaseAnalysisSessionDocument doc,
            List<NodeQualityReport> reports,
            AnalysisDeadlineStatus deadlineStatus,
            CaseGuardResult guard,
            Map<String, ResultTabMeta> resultMeta) {
        List<NodeQualityReport> effective = reports == null ? List.of() : reports;
        List<CriticalDefect> defects = collectDefects(effective);
        List<Map<String, String>> defectPlan = repairPolicy.planFromCriticalDefects(defects);
        if (guard != null && !defectPlan.isEmpty()) {
            List<Map<String, String>> existing =
                    guard.getRerunPlan() == null ? new ArrayList<>() : new ArrayList<>(guard.getRerunPlan());
            for (Map<String, String> row : defectPlan) {
                if (existing.stream().noneMatch(p -> Objects.equals(p.get("node"), row.get("node"))
                        && Objects.equals(p.get("reasonCode"), row.get("reasonCode")))) {
                    existing.add(row);
                }
            }
            guard.setRerunPlan(existing);
        }

        PublishEligibilityPolicy.Decision decision = publishEligibilityPolicy.evaluate(
                guard, effective, deadlineStatus, resultMeta);
        String blockedCode = decision.blockedCode();
        if (!decision.publishable() && blockedCode == null) {
            blockedCode = "BLOCKED_QUALITY";
        }
        if (!decision.publishable() && !defects.isEmpty() && defects.get(0).getCode() != null
                && "BLOCKED_QUALITY".equals(blockedCode)) {
            blockedCode = defects.get(0).getCode().name();
        }

        if (doc != null) {
            doc.setPublishable(decision.publishable());
            doc.setBlockedCode(blockedCode);
            doc.setPublishStatus(decision.publishStatus());
        }
        if (observationPublisher != null) {
            observationPublisher.publishP11(
                    decision.publishable() ? "P11_PUBLISHABLE" : "P11_BLOCK",
                    decision.publishable() ? "PASS" : "BLOCK",
                    blockedCode);
        }
        try {
            if (qualityFindingAdapter != null) {
                qualityFindingAdapter.record(doc, guard, decision);
            }
        } catch (RuntimeException observationFailure) {
            // 平台质量收据不得覆盖 P11 发布决策。
        }
        return new PublishOutcome(
                decision.publishable(), blockedCode, List.copyOf(defects), List.copyOf(defectPlan));
    }

    public static AnalysisDeadlineStatus resolveDeadlineStatus(CaseAnalysisSessionDocument doc) {
        if (doc == null || doc.getNodeRuns() == null) {
            return AnalysisDeadlineStatus.NORMAL;
        }
        AnalysisDeadlineStatus worst = AnalysisDeadlineStatus.NORMAL;
        for (NodeRunRecord run : doc.getNodeRuns()) {
            if (run == null || !StringUtils.hasText(run.getDeadlineStatus())) {
                continue;
            }
            try {
                AnalysisDeadlineStatus s = AnalysisDeadlineStatus.valueOf(run.getDeadlineStatus());
                if (rank(s) > rank(worst)) {
                    worst = s;
                }
            } catch (IllegalArgumentException ignored) {
                // ignore unknown
            }
        }
        return worst;
    }

    private static int rank(AnalysisDeadlineStatus s) {
        return switch (s) {
            case NORMAL -> 0;
            case WARNING_240S -> 1;
            case NO_NEW_LONG_TASK_260S -> 2;
            case FINALIZE_ONLY_280S -> 3;
            case TIMEOUT_300S -> 4;
        };
    }

    private static List<CriticalDefect> collectDefects(List<NodeQualityReport> reports) {
        List<CriticalDefect> out = new ArrayList<>();
        for (NodeQualityReport r : reports) {
            if (r == null || r.getCriticalDefects() == null) {
                continue;
            }
            for (CriticalDefect d : r.getCriticalDefects()) {
                if (d != null) {
                    out.add(d);
                }
            }
        }
        return out;
    }

    private static NodeQualityReport reportFromNodeRun(NodeRunRecord run) {
        if (run.getMeta() != null && run.getMeta().get("quality") instanceof NodeQualityReport report) {
            return report;
        }
        if (run.getQualityStatus() == null && run.getQualityScore() == null) {
            return null;
        }
        NodeQualityStatus status;
        try {
            status = run.getQualityStatus() == null
                    ? NodeQualityStatus.FAILED
                    : NodeQualityStatus.valueOf(run.getQualityStatus());
        } catch (IllegalArgumentException ex) {
            status = NodeQualityStatus.FAILED;
        }
        int score = run.getQualityScore() == null ? 0 : run.getQualityScore();
        return NodeQualityReport.builder()
                .nodeCode(run.getPromptNode())
                .score(score)
                .status(status)
                .criticalDefects(List.of())
                .build();
    }

    private static String moduleOfTab(String tabKey) {
        if (tabKey == null) {
            return "";
        }
        return switch (tabKey) {
            case "judgment" -> "judgment";
            case "lawApply", "law" -> "lawApply";
            case "opinion" -> "opinion";
            case "evidence" -> "evidence";
            case "extend" -> "extend";
            default -> tabKey;
        };
    }

    public record PublishOutcome(
            boolean publishable,
            String blockedCode,
            List<CriticalDefect> defects,
            List<Map<String, String>> repairPlan) {}
}
