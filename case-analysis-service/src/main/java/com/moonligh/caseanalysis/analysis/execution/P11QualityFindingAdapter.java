package com.moonligh.caseanalysis.analysis.execution;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.consult.framework.runtime.contract.AggregateRef;
import com.moonligh.consult.framework.runtime.contract.AggregateTypes;
import com.moonligh.consult.framework.runtime.quality.FindingSeverity;
import com.moonligh.consult.framework.runtime.quality.QualityFinding;
import com.moonligh.consult.framework.runtime.quality.QualityFindingPort;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PublishEligibilityPolicy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.extern.log4j.Log4j2;
import org.springframework.util.StringUtils;

/**
 * 把 P11 领域规则转成平台 QualityFinding。不改变 PublishEligibilityPolicy 决策。
 */
@Log4j2
public class P11QualityFindingAdapter {

    private final QualityFindingPort port;
    private final boolean writeEnabled;

    public P11QualityFindingAdapter(QualityFindingPort port, boolean writeEnabled) {
        this.port = port;
        this.writeEnabled = writeEnabled && port != null;
    }

    public void record(
            CaseAnalysisSessionDocument doc,
            CaseGuardResult guard,
            PublishEligibilityPolicy.Decision decision) {
        if (!writeEnabled || doc == null || !StringUtils.hasText(doc.getSessionId())) {
            return;
        }
        try {
            String runId = StringUtils.hasText(doc.getSessionId()) ? "p11-" + doc.getSessionId() : "p11-unknown";
            port.record(runId, aggregate(doc), toFindings(guard, decision));
        } catch (RuntimeException observationFailure) {
            log.warn("platform quality dual-write failed sessionId={}: {}",
                    doc.getSessionId(), observationFailure.getMessage());
        }
    }

    static List<QualityFinding> toFindings(CaseGuardResult guard, PublishEligibilityPolicy.Decision decision) {
        List<QualityFinding> findings = new ArrayList<>();
        if (guard != null && guard.getIssueItems() != null) {
            for (CaseGuardIssue issue : guard.getIssueItems()) {
                if (issue == null || !StringUtils.hasText(issue.getCode())) {
                    continue;
                }
                findings.add(new QualityFinding(
                        null,
                        issue.getCode(),
                        severityOf(issue.getSeverity()),
                        issue.getFieldPath(),
                        issue.getRepairStep(),
                        Map.of(
                                "runId", "p11",
                                "ruleVersion", "p11",
                                "detail", issue.getMessage() == null ? "" : issue.getMessage()),
                        "p11"));
            }
        }
        if (decision != null && !decision.publishable() && findings.isEmpty()) {
            findings.add(new QualityFinding(
                    null,
                    decision.blockedCode() == null ? "BLOCKED_QUALITY" : decision.blockedCode(),
                    FindingSeverity.BLOCK,
                    null,
                    "P11",
                    Map.of(),
                    "p11"));
        }
        return findings;
    }

    static FindingSeverity severityOf(String severity) {
        if ("BLOCK".equalsIgnoreCase(severity) || "BLOCKED".equalsIgnoreCase(severity)) {
            return FindingSeverity.BLOCK;
        }
        if ("WARN".equalsIgnoreCase(severity) || "PATCH".equalsIgnoreCase(severity)) {
            return FindingSeverity.WARN;
        }
        return FindingSeverity.PASS;
    }

    private static AggregateRef aggregate(CaseAnalysisSessionDocument doc) {
        return new AggregateRef(AggregateTypes.CASE_ANALYSIS, doc.getSessionId(), "demo-tenant", null);
    }
}
