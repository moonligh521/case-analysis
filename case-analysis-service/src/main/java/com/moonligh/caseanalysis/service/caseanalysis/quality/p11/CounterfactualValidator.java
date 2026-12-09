package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class CounterfactualValidator implements P11Validator {
    @Override
    public String name() {
        return "counterfactual";
    }

    @Override
    public List<P11QualityIssue> validate(P11ValidationContext context) {
        List<P11QualityIssue> out = new ArrayList<>(new CounterfactualEvaluator().evaluate(context));
        revisionBinding(context, out);
        contradictions(context, out);
        return out.stream().distinct().toList();
    }

    private static void revisionBinding(P11ValidationContext context, List<P11QualityIssue> out) {
        for (var block : P11ValidationSupport.resultBlocks(context.resultProjection())) {
            if (!context.issueRevision().equals(block.issueRevision())) {
                out.add(P11ValidationSupport.blocker(
                        "RESULT_ISSUE_REVISION_MISMATCH",
                        List.of(block.name(), String.valueOf(block.issueRevision()), context.issueRevision()),
                        "成果引用了另一 issueRevision",
                        P11ValidationSupport.RESULT_REPAIR));
            }
        }
    }

    private static void contradictions(P11ValidationContext context, List<P11QualityIssue> out) {
        Map<String, IssueConclusion.ConclusionType> expected = new LinkedHashMap<>();
        context.issueConclusions().forEach(c -> {
            if (c != null) expected.put(c.getIssueId(), c.getConclusionType());
        });
        for (var block : P11ValidationSupport.resultBlocks(context.resultProjection())) {
            for (Map<String, Object> statement : block.statements()) {
                if (statement == null || statement.get("issueId") == null
                        || statement.get("conclusionType") == null) continue;
                String issueId = String.valueOf(statement.get("issueId"));
                IssueConclusion.ConclusionType actual;
                try {
                    actual = IssueConclusion.ConclusionType.valueOf(
                            String.valueOf(statement.get("conclusionType")).toUpperCase());
                } catch (IllegalArgumentException ignored) {
                    actual = null;
                }
                if (expected.containsKey(issueId) && actual != expected.get(issueId)) {
                    out.add(P11ValidationSupport.blocker(
                            "RESULT_CONCLUSION_CONTRADICTION", List.of(block.name(), issueId),
                            "成果投影与 IssueConclusion 冲突",
                            P11ValidationSupport.RESULT_REPAIR));
                }
            }
        }
    }
}
