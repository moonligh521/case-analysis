package com.moonligh.caseanalysis.service.p01p02;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.KnowledgeStatus;

/**
 * P03+ 统一五类措辞。禁止把材料确认或字段确认说成已证明。
 */
public final class FactStrengthPhrase {

    public static final String PROMPT_RULE = """
            【事实强度措辞】对事实与结论只能使用五类措辞之一：已证明、材料初步支持、当事人主张、待核、冲突。
            禁止把文件确认、字段确认或合同条款写成已证明；无直接履行凭证时不得写已付款或已终验已证明。
            材料已确认字段最多写材料初步支持。用户陈述写当事人主张。未核验写待核。多方不一致写冲突。""";

    private FactStrengthPhrase() {}

    public static String zh(KnowledgeStatus status) {
        return zh(status == null ? null : status.name());
    }

    public static String zh(String raw) {
        if (raw == null || raw.isBlank()) {
            return "待核";
        }
        return switch (raw.trim().toUpperCase()) {
            case "CONFIRMED", "PROVEN" -> "已证明";
            case "MATERIAL_SUPPORTED" -> "材料初步支持";
            case "CLAIMED" -> "当事人主张";
            case "CONFLICTED", "CONFLICTING" -> "冲突";
            default -> "待核";
        };
    }
}
