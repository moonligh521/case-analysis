package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import com.moonligh.caseanalysis.domain.caseanalysis.model.ResultTabMeta;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.TabExecutionResult;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class StructuralValidator implements P11Validator {
    private static final List<String> TABS = List.of("judgment", "lawApply", "opinion", "evidence", "extend");
    private static final Set<String> SUCCESS_OUTCOMES = Set.of(
            "SUCCEEDED", TabExecutionResult.MODEL_OK, TabExecutionResult.MODEL_RETRY_OK,
            TabExecutionResult.RULE_BASED_OK, TabExecutionResult.FALLBACK_OK);
    private static final Set<String> NO_DATA_ALLOWED = Set.of("judgment", "lawApply");

    @Override
    public String name() {
        return "structural";
    }

    @Override
    public List<P11QualityIssue> validate(P11ValidationContext context) {
        List<P11QualityIssue> out = new ArrayList<>();
        for (String tab : TABS) {
            ResultTabMeta meta = context.resultMeta().get(tab);
            if (meta == null || !StringUtils.hasText(meta.getStatus())) {
                out.add(P11ValidationSupport.blocker(
                        "P11_TAB_STATUS_MISSING", List.of(tab),
                        "P06-P10 Tab 缺少明确终态: " + tab, P11ValidationSupport.RESULT_REPAIR));
            } else if ("NO_DATA".equalsIgnoreCase(meta.getStatus())) {
                if (NO_DATA_ALLOWED.contains(tab) && StringUtils.hasText(meta.getNoDataReason())) {
                    out.add(warning("P11_TAB_NO_DATA", List.of(tab), "Tab 明确无数据: " + tab, repair(tab)));
                } else {
                    out.add(P11ValidationSupport.blocker(
                            "P11_TAB_NOT_SUCCESS", List.of(tab), "Tab 无数据但缺少允许条件或原因", repair(tab)));
                }
            } else if (!success(meta)) {
                out.add(P11ValidationSupport.blocker(
                        "P11_TAB_NOT_SUCCESS", List.of(tab),
                        "P06-P10 Tab 未成功: " + tab + "=" + meta.getStatus(),
                        repair(tab)));
            } else if (TabExecutionResult.RULE_BASED_OK.equalsIgnoreCase(meta.getOutcome())
                    || TabExecutionResult.FALLBACK_OK.equalsIgnoreCase(meta.getOutcome())) {
                out.add(warning("P11_TAB_FALLBACK", List.of(tab),
                        "Tab 使用规则或 fallback 成果", repair(tab)));
            }
        }
        if (!StringUtils.hasText(context.resultRevision())
                || !context.issueRevision().equals(context.resultRevision())) {
            out.add(P11ValidationSupport.blocker(
                    "P11_STALE_RESULT",
                    List.of(String.valueOf(context.resultRevision()), context.issueRevision()),
                    "成果投影 revision 与当前 issueRevision 不一致",
                    P11ValidationSupport.RESULT_REPAIR));
        }
        if (context.evidenceMatrix().size() != context.propositions().size()) {
            out.add(P11ValidationSupport.blocker(
                    "P11_MATRIX_SIZE_MISMATCH",
                    List.of(String.valueOf(context.evidenceMatrix().size()),
                            String.valueOf(context.propositions().size())),
                    "证据矩阵行数必须等于命题数",
                    P11ValidationSupport.RESULT_REPAIR));
        }
        Set<String> propositions = new LinkedHashSet<>();
        context.propositions().forEach(p -> P11ValidationSupport.add(
                propositions, p == null ? null : p.getPropositionId()));
        context.evidenceMatrix().forEach(row -> {
            if (row == null || !propositions.contains(row.getPropositionId())) {
                out.add(P11ValidationSupport.blocker(
                        "P11_MATRIX_ROW_UNRESOLVED",
                        List.of(row == null ? "null" : String.valueOf(row.getPropositionId())),
                        "证据矩阵行无法解析到当前命题",
                        P11ValidationSupport.RESULT_REPAIR));
            } else if (!context.issueRevision().equals(row.getRevision())) {
                out.add(P11ValidationSupport.blocker(
                        "P11_MATRIX_ROW_STALE", List.of(row.getRowId()),
                        "证据矩阵行不是当前 issueRevision", P11ValidationSupport.RESULT_REPAIR));
            }
        });
        Set<String> canonical = P11ValidationSupport.canonicalIds(context);
        for (var block : P11ValidationSupport.resultBlocks(context.resultProjection())) {
            for (String id : block.canonicalIds()) {
                if (!canonical.contains(id)) {
                    out.add(P11ValidationSupport.blocker(
                            "P11_DANGLING_CANONICAL_REF", List.of(id),
                            block.name() + " 包含悬空 canonical ID", P11ValidationSupport.RESULT_REPAIR));
                }
            }
        }
        return distinct(out);
    }

    private static boolean success(ResultTabMeta meta) {
        String status = meta.getStatus();
        if ("COMPLETED".equalsIgnoreCase(status)
                || "SUCCESS".equalsIgnoreCase(status)
                || "SUCCEEDED".equalsIgnoreCase(status)) {
            return meta.getOutcome() == null
                    || SUCCESS_OUTCOMES.stream().anyMatch(v -> v.equalsIgnoreCase(meta.getOutcome()));
        }
        return false;
    }

    private static P11QualityIssue warning(String code, List<String> ids, String message, String repair) {
        return new P11QualityIssue(code, P11IssueSeverity.WARNING, ids, message, repair);
    }

    private static String repair(String tab) {
        return switch (tab) {
            case "judgment" -> "STEP4/P06";
            case "lawApply" -> "STEP4/P07";
            case "opinion" -> "STEP4/P08";
            case "evidence" -> "STEP4/P09";
            case "extend" -> "STEP4/P10";
            default -> P11ValidationSupport.RESULT_REPAIR;
        };
    }

    private static List<P11QualityIssue> distinct(List<P11QualityIssue> issues) {
        return issues.stream().distinct().toList();
    }
}
