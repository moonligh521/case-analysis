package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.analysis.P11FailClosedPolicy;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.util.StringUtils;

/**
 * P11 状态机：任一 BLOCK => BLOCKED 并给出定向 rerunPlan，禁止降级为人工复核放行。
 */
public final class P11GuardStatus {

    private P11GuardStatus() {}

    public static void apply(CaseGuardResult guard) {
        if (guard == null) {
            return;
        }
        boolean hasBlock = hasBlock(guard);
        boolean hasWarn = hasWarn(guard);
        guard.setRerunPlan(RepairPlanner.enrichPlan(guard));
        if (hasBlock) {
            guard.setPassed(false);
            guard.setStatus(P11FailClosedPolicy.BLOCKED);
            return;
        }
        if (hasWarn) {
            guard.setPassed(true);
            guard.setStatus(P11FailClosedPolicy.PASSED_WITH_WARNINGS);
            return;
        }
        guard.setPassed(true);
        guard.setStatus(P11FailClosedPolicy.PASSED);
    }

    public static void addBlock(
            CaseGuardResult guard,
            String code,
            String fieldPath,
            String module,
            String message,
            String reRunHint) {
        if (guard == null) {
            return;
        }
        guard.ensureMutableIssueLists();
        CaseGuardIssue issue = new CaseGuardIssue(code, "BLOCK", fieldPath, message);
        issue.setModule(module);
        issue.setReRunHint(reRunHint);
        guard.getIssueItems().add(issue);
        if (StringUtils.hasText(message) && !guard.getIssues().contains(message)) {
            guard.getIssues().add(message);
        }
        apply(guard);
    }

    static boolean hasBlock(CaseGuardResult guard) {
        if (guard.getIssueItems() != null) {
            for (CaseGuardIssue issue : guard.getIssueItems()) {
            if (issue != null && "BLOCK".equals(GuardSeverityParser.resolve(issue.getSeverity(), issue.getMessage()))) {
                    return true;
                }
            }
        }
        if (guard.getIssues() != null) {
            return guard.getIssues().stream()
                    .filter(StringUtils::hasText)
                    .anyMatch(issue -> "BLOCK".equals(GuardSeverityParser.parseMessage(issue)));
        }
        return false;
    }

    private static boolean hasWarn(CaseGuardResult guard) {
        if (guard.getIssueItems() != null) {
            for (CaseGuardIssue issue : guard.getIssueItems()) {
                if (issue != null && StringUtils.hasText(issue.getSeverity())
                        && !"BLOCK".equalsIgnoreCase(issue.getSeverity())) {
                    return true;
                }
            }
        }
        return guard.getIssues() != null && !guard.getIssues().isEmpty();
    }

    public static List<Map<String, String>> rerunPlan(CaseGuardResult guard) {
        List<Map<String, String>> plan = new ArrayList<>();
        if (guard == null || guard.getIssueItems() == null) {
            return plan;
        }
        for (CaseGuardIssue issue : guard.getIssueItems()) {
            if (issue == null || !"BLOCK".equals(GuardSeverityParser.resolve(issue.getSeverity(), issue.getMessage()))) {
                continue;
            }
            String node = nodeOf(issue);
            if (!StringUtils.hasText(node)) {
                continue;
            }
            Map<String, String> row = new LinkedHashMap<>();
            row.put("node", node);
            row.put("reason", StringUtils.hasText(issue.getMessage()) ? issue.getMessage() : issue.getCode());
            if (plan.stream().noneMatch(p -> node.equals(p.get("node")) && row.get("reason").equals(p.get("reason")))) {
                plan.add(row);
            }
        }
        return plan;
    }

    static String nodeOf(CaseGuardIssue issue) {
        return new RepairTargetResolver().resolvePrimaryNode(issue);
    }
}
