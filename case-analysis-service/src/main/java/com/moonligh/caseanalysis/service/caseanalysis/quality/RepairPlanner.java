package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.util.StringUtils;

/**
 * 将 P11 BLOCK 原因码映射到可执行的 rerun 节点；EXTERNAL/RETRIEVAL/IDENTITY 不进入 rerunPlan。
 * <p>路由委托 {@link RepairTargetResolver}，按 fieldPath/module/code 精确定位。
 */
public final class RepairPlanner {

    private static final QualityIssueClassifier DEFAULT_CLASSIFIER = new QualityIssueClassifier();
    private static final RepairTargetResolver TARGET_RESOLVER = new RepairTargetResolver();

    private RepairPlanner() {}

    public static String nodeOf(CaseGuardIssue issue) {
        if (issue != null && StringUtils.hasText(issue.getRepairStep())) {
            String step = issue.getRepairStep();
            for (String node : List.of("P02", "P03", "P04", "P05", "P06", "P07", "P08", "P09", "P10")) {
                if (step.contains(node)) {
                    return node;
                }
            }
        }
        return TARGET_RESOLVER.resolvePrimaryNode(issue);
    }

    public static List<Map<String, String>> enrichPlan(CaseGuardResult guard) {
        return enrichPlan(guard, DEFAULT_CLASSIFIER);
    }

    public static List<Map<String, String>> enrichPlan(CaseGuardResult guard, QualityIssueClassifier classifier) {
        QualityIssueClassifier c = classifier == null ? DEFAULT_CLASSIFIER : classifier;
        List<Map<String, String>> plan = new ArrayList<>();
        if (guard == null || guard.getIssueItems() == null) {
            return plan;
        }
        for (CaseGuardIssue issue : guard.getIssueItems()) {
            if (issue == null || !isExecutableIssue(issue)) {
                continue;
            }
            QualityIssueDisposition disposition = StringUtils.hasText(issue.getRepairStep())
                            && !issue.getRepairStep().contains("STEP1")
                    ? QualityIssueDisposition.REGENERATE_ONCE
                    : c.classify(issue);
            if (!c.allowsAutoRepair(disposition)) {
                continue;
            }
            String node = nodeOf(issue);
            if (!StringUtils.hasText(node)) {
                continue;
            }
            Map<String, String> row = new LinkedHashMap<>();
            row.put("node", node);
            row.put("reasonCode", issue.getCode() == null ? "QC_ISSUE" : issue.getCode());
            row.put("reason", StringUtils.hasText(issue.getMessage()) ? issue.getMessage() : issue.getCode());
            row.put("disposition", disposition.name());
            if ("P03".equals(node) && ("ATTACHMENT_FACT_LOST".equals(issue.getCode())
                    || "FACT_COMPLETENESS_MISSING".equals(issue.getCode()))) {
                row.put("prerequisites", "SYNC");
            }
            if (plan.stream().noneMatch(p -> node.equals(p.get("node")) && row.get("reason").equals(p.get("reason")))) {
                plan.add(row);
            }
            if (isPaymentPlanIssue(issue.getCode()) && disposition == QualityIssueDisposition.REGENERATE_ONCE) {
                for (String dependent : List.of("P06", "P07", "P08", "P09", "P10")) {
                    Map<String, String> rerun = new LinkedHashMap<>();
                    rerun.put("node", dependent);
                    rerun.put("reasonCode", issue.getCode());
                    rerun.put("reason", "付款计划修复后重新生成依赖成果");
                    rerun.put("prerequisites", "P03");
                    rerun.put("disposition", disposition.name());
                    plan.add(rerun);
                }
            }
        }
        return plan;
    }

    private static boolean isExecutableIssue(CaseGuardIssue issue) {
        if ("AUDIT_UNAVAILABLE".equals(issue.getCode())) {
            return false;
        }
        String severity = GuardSeverityParser.resolve(issue.getSeverity(), issue.getMessage());
        if ("BLOCK".equals(severity)) {
            return true;
        }
        return "PATCH".equals(severity) && "FACT_PROJECTION_STALE".equals(issue.getCode());
    }

    public static List<Integer> targetTabs(CaseGuardResult guard) {
        return targetTabs(guard, DEFAULT_CLASSIFIER);
    }

    public static List<Integer> targetTabs(CaseGuardResult guard, QualityIssueClassifier classifier) {
        QualityIssueClassifier c = classifier == null ? DEFAULT_CLASSIFIER : classifier;
        List<Integer> tabs = new ArrayList<>();
        if (guard == null || guard.getRerunPlan() == null) {
            return tabs;
        }
        for (Map<String, String> row : guard.getRerunPlan()) {
            if (row == null) {
                continue;
            }
            String disposition = row.get("disposition");
            if (StringUtils.hasText(disposition)
                    && !QualityIssueDisposition.REGENERATE_ONCE.name().equals(disposition)) {
                continue;
            }
            Integer tab = tabOf(row.get("node"));
            if (tab != null) {
                tabs.add(tab);
            }
        }
        if (guard.getIssueItems() != null) {
            for (CaseGuardIssue issue : guard.getIssueItems()) {
                if (issue == null || !"BLOCK".equals(GuardSeverityParser.resolve(issue.getSeverity(), issue.getMessage()))) {
                    continue;
                }
                if (!c.allowsAutoRepair(c.classify(issue))) {
                    continue;
                }
                if (isPaymentPlanIssue(issue.getCode())) {
                    tabs.add(4);
                    tabs.add(1);
                    tabs.add(2);
                    tabs.add(3);
                    tabs.add(5);
                }
            }
        }
        return tabs.stream().distinct().toList();
    }

    private static boolean isPaymentPlanIssue(String code) {
        return code != null && (code.startsWith("P03_PAYMENT_PHASE") || code.contains("PAYMENT_PHASE"));
    }

    static Integer tabOf(String node) {
        if (node == null) {
            return null;
        }
        return switch (node) {
            case "P06" -> 1;
            case "P07" -> 2;
            case "P08" -> 3;
            case "P09" -> 4;
            case "P10" -> 5;
            default -> null;
        };
    }
}
