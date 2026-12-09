package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 按 {@code fieldPath + module + code} 精确定位修复节点，禁止把 judgment 快照外引用误路由到 P09。
 */
@Component
public class RepairTargetResolver {

    public String resolvePrimaryNode(CaseGuardIssue issue) {
        if (issue == null) {
            return "";
        }
        String code = issue.getCode() == null ? "" : issue.getCode().trim();
        String fieldPath = issue.getFieldPath() == null ? "" : issue.getFieldPath().trim();
        String module = issue.getModule() == null ? "" : issue.getModule().trim();

        if ("SNAPSHOT_REFERENCE_UNRESOLVED".equals(code)
                || "CITATION_SOURCE_NOT_IN_SNAPSHOT".equals(code)
                || "CASE_SOURCE_INCONSISTENT".equals(code)
                || "CASE_SOURCE_MISMATCH".equals(code)) {
            String fromPath = pathToNode(fieldPath);
            if (StringUtils.hasText(fromPath)) {
                return fromPath;
            }
            return moduleToNode(module);
        }
        if ("PAYMENT_CONDITION_UNPROVEN".equals(code)) {
            // 外部缺证：人工补证为主；若必须重跑，按 module 指向输出节点
            return moduleToNode(module);
        }
        if ("CITATION_UNRESOLVED".equals(code)
                || "UNSTRUCTURED_CITATION".equals(code)
                || "CITATION_INSUFFICIENT".equals(code)) {
            if ("judgment".equals(module) || fieldPath.startsWith("judgment.")) {
                return "P06";
            }
            return "P07";
        }
        if ("PARTY_NAME_PENDING_VERIFY".equals(code) || "BLOCKED_QUALITY".equals(code)) {
            return ""; // 人工核验 / 质量门禁，不自动 repair
        }
        if ("BLOCKED_DEGRADED".equals(code)
                || "MODEL_EMPTY_RESPONSE".equals(code)
                || "MODEL_TIMEOUT".equals(code)) {
            return "P10";
        }
        if ("AUDIT_UNAVAILABLE".equals(code)) {
            return "";
        }
        if (code.startsWith("P03_") || code.contains("PAYMENT_PHASE")) {
            return "P03";
        }
        if ("FACT_PROJECTION_STALE".equals(code)) {
            return "P04";
        }
        if ("ATTACHMENT_FACT_LOST".equals(code) || "FACT_COMPLETENESS_MISSING".equals(code)) {
            return "P03";
        }
        if ("EVIDENCE_CLASSIFICATION_ONLY".equals(code)) {
            return "P09";
        }
        if ("EMPTY_SHELL".equals(code) || "SOURCE_TRACE_MISSING".equals(code)) {
            return moduleToNode(module);
        }
        String fromPath = pathToNode(fieldPath);
        if (StringUtils.hasText(fromPath)) {
            return fromPath;
        }
        return moduleToNode(module);
    }

    /** 从 binder 违规文案提取字段路径（空格前）。 */
    public static String fieldPathFromViolation(String violation) {
        if (!StringUtils.hasText(violation)) {
            return "results";
        }
        String v = violation.trim();
        int sp = v.indexOf(' ');
        return sp > 0 ? v.substring(0, sp).trim() : v;
    }

    public static String moduleFromFieldPath(String fieldPath) {
        if (!StringUtils.hasText(fieldPath)) {
            return "results";
        }
        String p = fieldPath.trim();
        if (p.equals("judgment") || p.startsWith("judgment.")) {
            return "judgment";
        }
        if (p.equals("lawApply") || p.equals("law") || p.startsWith("lawApply.") || p.startsWith("law.")) {
            return "lawApply";
        }
        if (p.equals("opinion") || p.startsWith("opinion.")) {
            return "opinion";
        }
        if (p.equals("evidence") || p.startsWith("evidence.")) {
            return "evidence";
        }
        if (p.equals("extend") || p.startsWith("extend.")) {
            return "extend";
        }
        if (p.startsWith("paymentPhases.") || p.startsWith("organize.")) {
            return "P03";
        }
        return "results";
    }

    public static String pathToNode(String fieldPath) {
        String module = moduleFromFieldPath(fieldPath);
        return moduleToNode(module);
    }

    public static String moduleToNode(String module) {
        if (!StringUtils.hasText(module)) {
            return "";
        }
        return switch (module.trim()) {
            case "judgment" -> "P06";
            case "lawApply", "law" -> "P07";
            case "opinion" -> "P08";
            case "evidence" -> "P09";
            case "extend" -> "P10";
            case "P03", "organize" -> "P03";
            case "dispute" -> "P04";
            default -> "";
        };
    }
}
