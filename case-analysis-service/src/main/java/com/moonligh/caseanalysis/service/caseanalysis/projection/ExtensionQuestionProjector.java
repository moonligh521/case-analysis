package com.moonligh.caseanalysis.service.caseanalysis.projection;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** P10 extends actions and unanswered questions only; it cannot create conclusions. */
@Component
public class ExtensionQuestionProjector implements ResultTabProjector {
    public static final Set<String> ASSERTION_FIELDS = Set.of("answer", "action");
    public static final Set<String> QUOTED_FIELDS = Set.of();
    public static final Set<String> NON_ASSERTION_FIELDS = Set.of("question");

    @Override
    public ResultProjectionTab tab() {
        return ResultProjectionTab.P10;
    }

    @Override
    public void project(IssueConclusionProjectionContext context, CaseAnalysisResults results) {
        List<Map<String, Object>> items = new ArrayList<>();
        Set<String> itemKeys = new LinkedHashSet<>();
        for (IssueConclusion conclusion : context.getIssueConclusions()) {
            for (String action : conclusion.getNextActions()) {
                addItem(items, itemKeys, context, conclusion,
                        "如何执行下一步行动：" + action + "？", action);
            }
            for (String condition : conclusion.getConditions()) {
                addItem(items, itemKeys, context, conclusion,
                        "条件“" + condition + "”是否已经满足？", "核实条件：" + condition);
            }
            for (String gap : conclusion.getEvidenceGapIds()) {
                addItem(items, itemKeys, context, conclusion,
                        "证据缺口“" + gap + "”如何补足？", "补足证据缺口：" + gap);
            }
            for (String element : conclusion.getUnprovenElementIds()) {
                addItem(items, itemKeys, context, conclusion,
                        "未证明要件“" + element + "”如何核实？", "核实未证明要件：" + element);
            }
        }
        for (var matrix : context.getEvidenceMatrix()) {
            if (matrix.getGap() == null || matrix.getGap().isBlank()) continue;
            IssueConclusion owner = context.getIssueConclusions().stream()
                    .filter(conclusion -> conclusion.getSupportingElementIds().stream().anyMatch(elementId ->
                            context.getElements().stream().anyMatch(element ->
                                    elementId.equals(element.getElementId())
                                            && element.getPropositionIds().contains(matrix.getPropositionId()))))
                    .findFirst()
                    .orElse(context.getIssueConclusions().get(0));
            addItem(items, itemKeys, context, owner,
                    "命题“" + matrix.getPropositionId() + "”的证据缺口如何处理？",
                    matrix.getAction());
        }
        if (items.isEmpty()) {
            for (IssueConclusion conclusion : context.getIssueConclusions()) {
                addItem(items, itemKeys, context, conclusion,
                        "当前争点是否仍有待核风险边界？", "保持未确定结论，补足待核事实后再评估");
            }
        }
        CaseAnalysisResults.ExtendBlock block = new CaseAnalysisResults.ExtendBlock();
        block.setItems(items);
        block.setQuestions(items.stream().map(item -> String.valueOf(item.get("question"))).toList());
        block.setSessionId(context.getSessionId());
        block.setIssueRevision(context.getIssueRevision());
        block.setIssueIds(ProjectionSupport.issueIds(context));
        block.setCanonicalIds(ProjectionSupport.canonicalIds(context));
        List<SourceRef> refs = ProjectionSupport.sourceRefs(context);
        block.setSourceRefs(refs);
        block.setSourceIds(ProjectionSupport.sourceIds(refs));
        results.setExtend(block);
    }

    private static void addItem(
            List<Map<String, Object>> items,
            Set<String> keys,
            IssueConclusionProjectionContext context,
            IssueConclusion conclusion,
            String question,
            String action) {
        String key = conclusion.getIssueId() + "|" + question;
        if (!keys.add(key)) return;
        Map<String, Object> item = ProjectionSupport.row(context, conclusion);
        item.put("question", question);
        item.put("answer", "待进一步核实/执行“" + action + "”；完成前不新增或改变任何实体结论。");
        item.put("action", action);
        items.add(item);
    }
}
