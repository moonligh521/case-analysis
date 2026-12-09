package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceAnchor;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.util.StringUtils;

/** 构造 {@link PendingCheck} 的工厂方法。 */
public final class PendingCheckFactory {

    private PendingCheckFactory() {}

    public static PendingCheck deterministic(
            String checkId,
            String category,
            String message,
            String impact,
            String producer) {
        PendingCheck item = base(checkId, "DETERMINISTIC_GAP", "P0", category, message, impact, producer);
        item.setUserActionRequired(true);
        return item;
    }

    public static PendingCheck deterministic(
            String checkId,
            String category,
            String message,
            String impact,
            String producer,
            List<EvidenceAnchor> anchors,
            List<String> phaseIds) {
        PendingCheck item = deterministic(checkId, category, message, impact, producer);
        if (anchors != null) {
            item.getAnchors().addAll(anchors);
        }
        if (phaseIds != null) {
            item.getPaymentPhaseIds().addAll(phaseIds);
        }
        return item;
    }

    public static PendingCheck aiCandidate(String message) {
        String normalized = normalizeForId(message);
        PendingCheck item = base(
                "AI_CANDIDATE:" + sha256Prefix(normalized, 16),
                "AI_CANDIDATE",
                "P2",
                "GENERAL",
                message.startsWith("[AI归纳，待核]") ? message : "[AI归纳，待核] " + message.trim(),
                "AI 归纳事实尚未锚定材料，需律师核对后确认或补充证据。",
                "OrganizeOutputGuard");
        item.setUserActionRequired(true);
        return item;
    }

    public static PendingCheck conflict(String message, String producer) {
        PendingCheck item = base(
                "CONFLICT:" + sha256Prefix(normalizeForId(message), 12),
                "CONFLICT",
                "P1",
                "GENERAL",
                message,
                "事实或材料存在冲突，需人工核对。",
                producer);
        item.setUserActionRequired(true);
        return item;
    }

    public static PendingCheck userInputRequired(String message, String producer) {
        PendingCheck item = base(
                "USER_INPUT:" + sha256Prefix(normalizeForId(message), 12),
                "USER_INPUT_REQUIRED",
                "P2",
                "GENERAL",
                message,
                "需用户补充说明或材料。",
                producer);
        item.setUserActionRequired(true);
        return item;
    }

    public static PendingCheck completenessHint(String key, String action) {
        PendingCheck item = base(
                PendingCheckIds.COMPLETENESS_PREFIX + key,
                "DETERMINISTIC_GAP",
                "P1",
                "COMPLETENESS",
                action,
                "影响案情完整度评估与后续争点分析。",
                "FactCompletenessProfiler");
        item.setUserActionRequired(false);
        return item;
    }

    public static PendingCheck scenarioElementMissing(String capabilityCode, String name, String impact) {
        String safeCode = capabilityCode == null ? "GENERAL" : capabilityCode;
        String checkId = PendingCheckIds.SCENARIO_PREFIX + safeCode + ":" + sha256Prefix(normalizeForId(name), 8);
        PendingCheck item = base(
                checkId,
                "DETERMINISTIC_GAP",
                "P1",
                "SCENARIO",
                "待核：" + name + "。" + impact,
                impact,
                "ScenarioCapability");
        item.setUserActionRequired(true);
        return item;
    }

    public static PendingCheck factConflict(
            com.moonligh.caseanalysis.domain.caseanalysis.enterprise.EvidenceFact a,
            com.moonligh.caseanalysis.domain.caseanalysis.enterprise.EvidenceFact b,
            String resolution) {
        EvidenceAnchor leftAnchor = anchorFromEnterpriseFact(a);
        EvidenceAnchor rightAnchor = anchorFromEnterpriseFact(b);
        String leftValue = a == null || a.getValue() == null ? null : String.valueOf(a.getValue());
        String rightValue = b == null || b.getValue() == null ? null : String.valueOf(b.getValue());
        String field = a == null || a.getType() == null ? "FACT" : a.getType();
        return factConflict(a, b, leftAnchor, rightAnchor, field, leftValue, rightValue);
    }

    public static PendingCheck factConflict(
            com.moonligh.caseanalysis.domain.caseanalysis.enterprise.EvidenceFact a,
            com.moonligh.caseanalysis.domain.caseanalysis.enterprise.EvidenceFact b,
            EvidenceAnchor leftAnchor,
            EvidenceAnchor rightAnchor,
            String conflictField,
            String leftValue,
            String rightValue) {
        if (leftAnchor == null || rightAnchor == null
                || !StringUtils.hasText(conflictField)
                || !StringUtils.hasText(leftValue)
                || !StringUtils.hasText(rightValue)) {
            return null;
        }
        String leftId = a == null || a.getId() == null ? "A" : a.getId();
        String rightId = b == null || b.getId() == null ? "B" : b.getId();
        String checkId = PendingCheckIds.CONFLICT_PREFIX + "FACT:" + leftId + ":" + rightId;
        String fieldLabel = humanConflictField(conflictField);
        String leftLoc = formatAnchorLocation(leftAnchor);
        String rightLoc = formatAnchorLocation(rightAnchor);
        String message = "冲突字段：" + fieldLabel + "\n"
                + "材料 A：" + leftLoc + " —— “" + truncate(leftValue, 80) + "”\n"
                + "材料 B：" + rightLoc + " —— “" + truncate(rightValue, 80) + "”\n"
                + "待确认：两份材料是否对应同一合同、同一事项与同一时间范围。";
        PendingCheck item = base(
                checkId,
                "CONFLICT",
                "P0",
                "CONFLICT",
                message,
                "同一事实存在材料冲突，需人工确认",
                "FactConflictResolver");
        item.setUserActionRequired(true);
        item.setConflictField(conflictField);
        item.setLeftValue(leftValue);
        item.setRightValue(rightValue);
        item.setSemanticTopic("CONFLICT_" + conflictField);
        item.getAnchors().add(leftAnchor);
        item.getAnchors().add(rightAnchor);
        return item;
    }

    private static EvidenceAnchor anchorFromEnterpriseFact(
            com.moonligh.caseanalysis.domain.caseanalysis.enterprise.EvidenceFact fact) {
        if (fact == null) {
            return null;
        }
        if (!StringUtils.hasText(fact.getSourceLocator())
                && !StringUtils.hasText(fact.getQuote())
                && fact.getValue() == null) {
            return null;
        }
        EvidenceAnchor anchor = new EvidenceAnchor();
        anchor.setFactId(fact.getId());
        if (StringUtils.hasText(fact.getSourceLocator())) {
            anchor.setFileName(fact.getSourceLocator());
        }
        anchor.setQuote(StringUtils.hasText(fact.getQuote()) ? fact.getQuote() : String.valueOf(fact.getValue()));
        if (!StringUtils.hasText(anchor.getQuote())) {
            return null;
        }
        return anchor;
    }

    private static String formatAnchorLocation(EvidenceAnchor anchor) {
        String name = StringUtils.hasText(anchor.getFileName()) ? anchor.getFileName() : "材料";
        if (anchor.getPageFrom() != null && anchor.getPageFrom() > 0) {
            return name + " p." + anchor.getPageFrom();
        }
        return name;
    }

    private static String humanConflictField(String field) {
        return switch (field) {
            case "CONTRACT_PARTY" -> "合同主体";
            case "CONTRACT_AMOUNT" -> "合同金额";
            case "PAYMENT_AMOUNT" -> "已付款金额";
            case "PAYMENT_STATUS" -> "付款状态";
            case "ACCEPTANCE_STATUS" -> "终验状态";
            case "CONTRACT_DATE" -> "合同签订日期";
            default -> field;
        };
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return "";
        }
        String t = text.replaceAll("\\s+", " ").trim();
        return t.length() <= max ? t : t.substring(0, max) + "…";
    }

    public static PendingCheck fromLegacyString(String text, String producer) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.startsWith("[AI归纳，待核]") || trimmed.startsWith("[AI分析]")) {
            return aiCandidate(trimmed.replaceFirst("^\\[AI分析\\]\\s*", ""));
        }
        if (trimmed.startsWith("待补：") || trimmed.startsWith("待核：")) {
            String checkId = mapLegacyDeterministicId(trimmed);
            PendingCheck item = deterministic(
                    checkId,
                    legacyCategory(checkId),
                    trimmed,
                    legacyImpact(checkId),
                    producer == null ? "LEGACY_MIGRATION" : producer);
            return item;
        }
        if (trimmed.startsWith("[系统]")) {
            PendingCheck item = base(
                    "SYSTEM:" + sha256Prefix(normalizeForId(trimmed), 12),
                    "USER_INPUT_REQUIRED",
                    "P2",
                    "GENERAL",
                    trimmed,
                    "系统提示，需律师关注。",
                    "LEGACY_MIGRATION");
            return item;
        }
        return aiCandidate(trimmed);
    }

    public static EvidenceAnchor anchorFromFact(EvidenceFact fact) {
        if (fact == null) {
            return null;
        }
        EvidenceAnchor anchor = new EvidenceAnchor();
        anchor.setFileName(fact.materialName());
        anchor.setPageFrom(fact.pageNo());
        anchor.setPageTo(fact.pageNo());
        anchor.setFactId(fact.sourceFactId());
        anchor.setQuote(fact.text());
        return anchor;
    }

    private static PendingCheck base(
            String checkId,
            String kind,
            String priority,
            String category,
            String message,
            String impact,
            String producer) {
        PendingCheck item = new PendingCheck();
        item.setCheckId(checkId);
        item.setKind(kind);
        item.setPriority(priority);
        item.setStatus("PENDING");
        item.setMessage(message);
        item.setImpact(impact);
        item.setCategory(category);
        item.setProducer(producer);
        return item;
    }

    static String mapLegacyDeterministicId(String text) {
        if (text.contains("项目方") && (text.contains("回款") || text.contains("97%"))) {
            return PendingCheckIds.PROJECT_PAYMENT_97;
        }
        if (text.contains("发票") || text.contains("送达") || text.contains("签收")) {
            return PendingCheckIds.INVOICE_AND_DELIVERY;
        }
        if (text.contains("流水") || text.contains("核销")) {
            return PendingCheckIds.PAID_AMOUNT_FLOW;
        }
        if (text.contains("终验") || text.contains("竣工验收") || text.contains("质保届满")) {
            return PendingCheckIds.FINAL_ACCEPTANCE_REPORT;
        }
        if (text.contains("整改") || text.contains("质量异议") || text.contains("维修")) {
            if (text.startsWith("待核：") && text.contains("整改事项")) {
                return PendingCheckIds.ACCEPTANCE_MATERIAL_RELATION;
            }
            return PendingCheckIds.RECTIFICATION_AND_QUALITY;
        }
        if (text.contains("补充协议") || text.contains("变更")) {
            return PendingCheckIds.CONTRACT_CHANGE;
        }
        return "LEGACY:" + sha256Prefix(normalizeForId(text), 16);
    }

    private static String legacyCategory(String checkId) {
        return switch (checkId) {
            case PendingCheckIds.PROJECT_PAYMENT_97 -> "CONTRACT_PAYMENT";
            case PendingCheckIds.INVOICE_AND_DELIVERY -> "INVOICE";
            case PendingCheckIds.PAID_AMOUNT_FLOW -> "PAYMENT";
            case PendingCheckIds.FINAL_ACCEPTANCE_REPORT -> "ACCEPTANCE";
            case PendingCheckIds.RECTIFICATION_AND_QUALITY, PendingCheckIds.ACCEPTANCE_MATERIAL_RELATION -> "QUALITY";
            case PendingCheckIds.CONTRACT_CHANGE -> "CONTRACT";
            default -> "GENERAL";
        };
    }

    private static String legacyImpact(String checkId) {
        return switch (checkId) {
            case PendingCheckIds.PROJECT_PAYMENT_97 -> "影响合同第3.3条约定的37%货款付款条件是否成就";
            case PendingCheckIds.INVOICE_AND_DELIVERY -> "影响各期开票及付款条件是否成就";
            case PendingCheckIds.PAID_AMOUNT_FLOW -> "影响已付款金额及对应期次核销认定";
            case PendingCheckIds.FINAL_ACCEPTANCE_REPORT -> "影响终验及质保期相关付款条件是否成就";
            case PendingCheckIds.RECTIFICATION_AND_QUALITY -> "影响验收结论及质保责任认定";
            case PendingCheckIds.ACCEPTANCE_MATERIAL_RELATION -> "影响验收材料与本合同的关联及终验认定";
            default -> "影响相关事实认定与请求范围评估";
        };
    }

    static String normalizeForId(String text) {
        if (text == null) {
            return "";
        }
        return text.trim()
                .replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT);
    }

    static String sha256Prefix(String value, int len) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                out.append(String.format("%02x", b));
            }
            return out.substring(0, Math.min(len, out.length()));
        } catch (Exception e) {
            return Integer.toHexString(value.hashCode());
        }
    }
}
