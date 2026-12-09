package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CriticalDefectCode;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.RepairTarget;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CriticalDefect;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** P11 自动修复的唯一准入点；CriticalDefect → RepairTarget 为不可变映射。 */
@Component
public class P11UpstreamRepairPolicy {
    private static final int MAX_ATTEMPTS_PER_FACT_KEY = 1;

    private static final List<String> P03_DOWNSTREAM =
            List.of("P03", "P04", "P05", "P06", "P07", "P08", "P09", "P10");
    private static final List<String> P02_DOWNSTREAM =
            List.of("P02", "P03", "P04", "P05", "P06", "P07", "P08", "P09", "P10");

    /** 设计 §9.2：CriticalDefectCode → RepairTarget（不可变）。 */
    public static final Map<CriticalDefectCode, RepairTarget> CRITICAL_DEFECT_TARGETS;

    static {
        EnumMap<CriticalDefectCode, RepairTarget> m = new EnumMap<>(CriticalDefectCode.class);
        m.put(CriticalDefectCode.PARTY_POLLUTION, RepairTarget.MANUAL_REQUIRED);
        m.put(CriticalDefectCode.PAYMENT_LEDGER_INCOMPLETE, RepairTarget.P02_AND_DOWNSTREAM);
        m.put(CriticalDefectCode.PAYMENT_CONDITION_OVERSTATED, RepairTarget.P03_AND_DOWNSTREAM);
        m.put(CriticalDefectCode.CITATION_UNRESOLVED, RepairTarget.P05_AND_AFFECTED_TABS);
        m.put(CriticalDefectCode.ATTACHMENT_COVERAGE_MISSING, RepairTarget.P09_ONLY);
        m.put(CriticalDefectCode.RESULT_TAB_FAILED, RepairTarget.FAILED_TAB_ONLY);
        m.put(CriticalDefectCode.RESULT_SHELL_OUTPUT, RepairTarget.AFFECTED_TAB_ONLY);
        m.put(CriticalDefectCode.FACT_SOURCE_MISSING, RepairTarget.P02_AND_DOWNSTREAM);
        m.put(CriticalDefectCode.REVISION_MISMATCH, RepairTarget.REVISION_REALIGN);
        m.put(CriticalDefectCode.P01_KEY_FIELD_LOW_CONFIDENCE, RepairTarget.P01_ONLY);
        m.put(CriticalDefectCode.FACT_EVIDENCE_MISSING, RepairTarget.P02_AND_DOWNSTREAM);
        m.put(CriticalDefectCode.FACT_CONFLICT_UNRESOLVED, RepairTarget.MANUAL_REQUIRED);
        m.put(CriticalDefectCode.AUTHORITY_TIME_UNRESOLVED, RepairTarget.P05_AND_AFFECTED_TABS);
        m.put(CriticalDefectCode.AUTHORITY_NOT_SUPPORTING_CLAIM, RepairTarget.P05_AND_AFFECTED_TABS);
        m.put(CriticalDefectCode.COUNTER_AUTHORITY_UNADDRESSED, RepairTarget.P05_AND_AFFECTED_TABS);
        m.put(CriticalDefectCode.TOOL_POLICY_VIOLATION, RepairTarget.MANUAL_REQUIRED);
        m.put(CriticalDefectCode.REPAIR_REVALIDATION_FAILED, RepairTarget.MANUAL_REQUIRED);
        CRITICAL_DEFECT_TARGETS = Map.copyOf(m);
    }

    private final QualityIssueClassifier classifier;

    public P11UpstreamRepairPolicy(QualityIssueClassifier classifier) {
        this.classifier = classifier;
    }

    public RepairTarget targetOf(CriticalDefectCode code) {
        if (code == null) {
            return null;
        }
        return CRITICAL_DEFECT_TARGETS.get(code);
    }

    /**
     * 缺陷只重跑目标节点：按 RepairTarget 展开为节点码列表。
     * tab-scoped 目标依赖 {@code affectedNode}（如 P08 / judgment）。
     */
    public List<String> nodesToRerun(CriticalDefectCode code, String affectedNode) {
        RepairTarget target = targetOf(code);
        if (target == null) {
            return List.of();
        }
        return switch (target) {
            case MANUAL_REQUIRED -> List.of();
            case P03_AND_DOWNSTREAM -> P03_DOWNSTREAM;
            case P02_AND_DOWNSTREAM -> P02_DOWNSTREAM;
            case P05_AND_AFFECTED_TABS -> {
                List<String> nodes = new ArrayList<>();
                nodes.add("P05");
                String tab = normalizeResultNode(affectedNode);
                if (StringUtils.hasText(tab) && !"P05".equals(tab)) {
                    nodes.add(tab);
                } else {
                    nodes.addAll(List.of("P06", "P07"));
                }
                yield List.copyOf(nodes);
            }
            case P09_ONLY -> List.of("P09");
            case P10_ONLY -> List.of("P10");
            case P01_ONLY -> List.of("P01");
            case FAILED_TAB_ONLY, AFFECTED_TAB_ONLY, REVISION_REALIGN -> {
                String tab = normalizeResultNode(affectedNode);
                yield StringUtils.hasText(tab) ? List.of(tab) : List.of();
            }
        };
    }

    /** 将关键缺陷列表展开为 rerunPlan 行（仅含目标节点，不扩写无关节点）。 */
    public List<Map<String, String>> planFromCriticalDefects(List<CriticalDefect> defects) {
        List<Map<String, String>> plan = new ArrayList<>();
        if (defects == null || defects.isEmpty()) {
            return plan;
        }
        for (CriticalDefect defect : defects) {
            if (defect == null || defect.getCode() == null) {
                continue;
            }
            RepairTarget target = targetOf(defect.getCode());
            if (target == RepairTarget.MANUAL_REQUIRED || target == null) {
                Map<String, String> row = new LinkedHashMap<>();
                row.put("node", "");
                row.put("reasonCode", defect.getCode().name());
                row.put("reason", StringUtils.hasText(defect.getMessage())
                        ? defect.getMessage()
                        : defect.getCode().name());
                row.put("disposition", QualityIssueDisposition.IDENTITY_PENDING_VERIFY.name());
                row.put("repairTarget", RepairTarget.MANUAL_REQUIRED.name());
                row.put("repairKind", "MANUAL");
                if (plan.stream().noneMatch(p -> defect.getCode().name().equals(p.get("reasonCode"))
                        && "MANUAL".equals(p.get("repairKind")))) {
                    plan.add(row);
                }
                continue;
            }
            String affected = firstNonBlank(defect.getFieldPath(), defect.getReRunHint());
            final RepairTarget effectiveTarget;
            final String effectiveAffected;
            if (defect.getCode() == CriticalDefectCode.RESULT_TAB_FAILED
                    && isP10Affected(affected, defect.getMessage())) {
                effectiveTarget = RepairTarget.P10_ONLY;
                effectiveAffected = "P10";
            } else {
                effectiveTarget = target;
                effectiveAffected = affected;
            }
            List<String> nodes = effectiveTarget == RepairTarget.P10_ONLY
                    ? List.of("P10")
                    : nodesToRerun(defect.getCode(), effectiveAffected);
            for (String node : nodes) {
                Map<String, String> row = new LinkedHashMap<>();
                row.put("node", node);
                row.put("reasonCode", defect.getCode().name());
                row.put("reason", StringUtils.hasText(defect.getMessage())
                        ? defect.getMessage()
                        : defect.getCode().name());
                row.put("disposition", QualityIssueDisposition.REGENERATE_ONCE.name());
                row.put("repairTarget", String.valueOf(effectiveTarget));
                row.put("repairKind", "AUTO");
                if (plan.stream().noneMatch(p -> node.equals(p.get("node"))
                        && defect.getCode().name().equals(p.get("reasonCode")))) {
                    plan.add(row);
                }
            }
        }
        return plan;
    }

    private static boolean isP10Affected(String affected, String message) {
        String a = affected == null ? "" : affected.toLowerCase();
        String m = message == null ? "" : message.toUpperCase();
        return a.contains("p10")
                || a.contains("extend")
                || m.contains("MODEL_EMPTY")
                || m.contains("P10 ");
    }

    public Decision decide(
            CaseAnalysisSessionDocument doc,
            CaseGuardResult guard,
            CaseKnowledgeGraph graph,
            Set<String> repairedKeys) {
        if (LegacySessionSupport.isLegacyUntraceable(doc)) {
            return Decision.manual(LegacySessionSupport.LEGACY_CODE + "：旧会话禁止自动 repair");
        }
        return decide(guard, graph, repairedKeys);
    }

    public Decision decide(CaseGuardResult guard, CaseKnowledgeGraph graph, Set<String> repairedKeys) {
        if (guard == null || Boolean.TRUE.equals(guard.getPassed())) {
            return Decision.manual("无可安全自动修复项");
        }
        List<Integer> tabs = new ArrayList<>();
        if (guard.getRerunPlan() != null) {
            for (Map<String, String> row : guard.getRerunPlan()) {
                if (row == null) {
                    continue;
                }
                String disposition = row.get("disposition");
                if (!StringUtils.hasText(disposition) && StringUtils.hasText(row.get("reasonCode"))) {
                    disposition = classifier.classify(
                                    new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue(
                                            row.get("reasonCode"), "BLOCK", null, row.get("reason")))
                            .name();
                }
                if (!QualityIssueDisposition.REGENERATE_ONCE.name().equals(disposition)) {
                    continue;
                }
                Integer tab = RepairPlanner.tabOf(row.get("node"));
                if (tab != null) {
                    tabs.add(tab);
                }
            }
        }
        tabs = tabs.stream().distinct().sorted().collect(Collectors.toCollection(ArrayList::new));
        if (tabs.isEmpty()) {
            return Decision.manual("仅有 EXTERNAL/RETRIEVAL/IDENTITY/PATCH 项，禁止自动 repair");
        }
        String key = "RERUN:BATCH:" + tabs.stream().map(String::valueOf).collect(Collectors.joining(","));
        if (repairedKeys != null && repairedKeys.contains(key)) {
            return Decision.manual("已尝试定向重跑 batch=" + tabs);
        }
        return Decision.auto(key, MAX_ATTEMPTS_PER_FACT_KEY, tabs);
    }

    private static String normalizeResultNode(String affected) {
        if (!StringUtils.hasText(affected)) {
            return "";
        }
        String t = affected.trim();
        if (t.matches("P0[1-9]|P10|P11")) {
            return t;
        }
        String lower = t.toLowerCase();
        if (lower.contains("judgment") || lower.contains("p06")) {
            return "P06";
        }
        if (lower.contains("law") || lower.contains("p07")) {
            return "P07";
        }
        if (lower.contains("opinion") || lower.contains("p08")) {
            return "P08";
        }
        if (lower.contains("evidence") || lower.contains("p09")) {
            return "P09";
        }
        if (lower.contains("extend") || lower.contains("p10")) {
            return "P10";
        }
        return "";
    }

    private static String firstNonBlank(String a, String b) {
        if (StringUtils.hasText(a)) {
            return a;
        }
        return StringUtils.hasText(b) ? b : "";
    }

    public record Decision(boolean automatic, String factKey, int maxAttempts, List<Integer> targetTabs, String reason) {
        static Decision auto(String key, int maxAttempts, List<Integer> targetTabs) {
            return new Decision(true, key, maxAttempts, List.copyOf(targetTabs), "已确认材料可定向重抽");
        }

        static Decision manual(String reason) {
            return new Decision(false, null, 0, List.of(), reason);
        }
    }
}
