package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.PaymentConditionStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.service.caseanalysis.projection.ProjectionAssertionFieldContract;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 付款期仍为 UNPROVEN/CONFLICTED 时，把成果断言里的「应当支付/已到期」改成待核表述。
 * 不改 P11 校验器本身；引用的当事人主张原文不改。
 */
@Component
public class UnprovenPaymentAssertionSanitizer {

    private static final String[][] REPLACEMENTS = {
            {"付款条件均已成就", "付款条件尚未逐期证明成就"},
            {"付款条件已成就", "付款条件尚未证明成就"},
            {"各期均已到期", "各期是否到期仍待核"},
            {"应当支付", "暂不能确认应予支付"},
            {"应全额支持", "暂不能全额支持"},
            {"当然到期", "不得认定当然到期"},
            {"当然支持", "不得认定当然支持"},
            {"应支付", "暂不能确认应予支付"},
            {"已逾期", "逾期起算日待核"},
            {"已到期", "尚未证明到期"}
    };

    public void sanitize(CaseAnalysisResults results, CaseOrganizeSnapshot organize) {
        if (results == null || !hasUnprovenOrConflicted(organize)) {
            return;
        }
        if (results.getOpinion() != null) {
            rewriteRows("opinion", results.getOpinion().getSections());
        }
        if (results.getJudgment() != null) {
            CaseAnalysisResults.JudgmentBlock judgment = results.getJudgment();
            judgment.setNote(soften(judgment.getNote()));
            judgment.setSupportingFactors(softenList(judgment.getSupportingFactors()));
            judgment.setUnfavorableFactors(softenList(judgment.getUnfavorableFactors()));
            rewriteRows("judgment", judgment.getConclusionScopes());
            rewriteRows("judgment", judgment.getSimilarCases());
        }
        if (results.getEvidence() != null) {
            rewriteRows("evidence", results.getEvidence().getExisting());
            rewriteRows("evidence", results.getEvidence().getToCollect());
        }
        if (results.getExtend() != null) {
            rewriteRows("extend", results.getExtend().getItems());
        }
    }

    public static String soften(String text) {
        if (!StringUtils.hasText(text)) {
            return text;
        }
        if (!looksStrong(PaymentConclusionGate.stripNegations(text))) {
            return text;
        }
        String out = text;
        for (String[] pair : REPLACEMENTS) {
            out = out.replace(pair[0], pair[1]);
        }
        return out;
    }

    private static boolean hasUnprovenOrConflicted(CaseOrganizeSnapshot organize) {
        if (organize == null || organize.getPaymentPhases() == null || organize.getPaymentPhases().isEmpty()) {
            return false;
        }
        for (ContractPaymentPhase phase : organize.getPaymentPhases()) {
            if (phase == null) {
                continue;
            }
            PaymentConditionStatus st = phase.conditionStatusEnum();
            if (st == PaymentConditionStatus.UNPROVEN || st == PaymentConditionStatus.CONFLICTED) {
                return true;
            }
            String raw = phase.getConditionStatus();
            if (raw != null && ("UNPROVEN".equalsIgnoreCase(raw.trim())
                    || "CONFLICTED".equalsIgnoreCase(raw.trim()))) {
                return true;
            }
        }
        return false;
    }

    private static boolean looksStrong(String stripped) {
        if (!StringUtils.hasText(stripped)) {
            return false;
        }
        String lower = stripped.toLowerCase();
        return lower.contains("付款条件已成就")
                || lower.contains("付款条件均已成就")
                || lower.contains("已到期")
                || lower.contains("应当支付")
                || lower.contains("应支付")
                || lower.contains("当然支持")
                || lower.contains("当然到期")
                || lower.contains("已逾期")
                || lower.contains("应全额支持");
    }

    private static void rewriteRows(String projection, List<Map<String, Object>> rows) {
        if (rows == null) {
            return;
        }
        for (Map<String, Object> row : rows) {
            rewriteRow(projection, row);
        }
    }

    private static void rewriteRow(String projection, Map<String, Object> row) {
        if (row == null) {
            return;
        }
        for (String key : new ArrayList<>(row.keySet())) {
            if (ProjectionAssertionFieldContract.role(projection, key)
                    != ProjectionAssertionFieldContract.FieldRole.ASSERTION) {
                continue;
            }
            row.put(key, rewriteValue(row.get(key)));
        }
    }

    private static Object rewriteValue(Object value) {
        if (value instanceof CharSequence text) {
            return soften(text.toString());
        }
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>(list.size());
            for (Object item : list) {
                out.add(rewriteValue(item));
            }
            return out;
        }
        if (value instanceof Map<?, ?> map) {
            Map<Object, Object> out = new LinkedHashMap<>();
            map.forEach((k, v) -> {
                if (ProjectionAssertionFieldContract.excludedNestedField(k)) {
                    out.put(k, v);
                } else {
                    out.put(k, rewriteValue(v));
                }
            });
            return out;
        }
        return value;
    }

    private static List<String> softenList(List<String> values) {
        if (values == null || values.isEmpty()) {
            return values;
        }
        List<String> out = new ArrayList<>(values.size());
        for (String value : values) {
            out.add(soften(value));
        }
        return out;
    }
}
