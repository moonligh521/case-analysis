package com.moonligh.caseanalysis.service.caseanalysis.projection;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** P08 groups the immutable P05 conclusion, both parties' arguments, and conditions by issue. */
@Component
public class OpinionConclusionProjector implements ResultTabProjector {
    public static final Set<String> ASSERTION_FIELDS =
            Set.of("conclusion", "conditions", "body", "points", "actions", "nextActions");
    public static final Set<String> QUOTED_FIELDS = Set.of("partyArguments");
    public static final Set<String> NON_ASSERTION_FIELDS = Set.of("heading", "conclusionType");

    @Override
    public ResultProjectionTab tab() {
        return ResultProjectionTab.P08;
    }

    @Override
    public void project(IssueConclusionProjectionContext context, CaseAnalysisResults results) {
        List<Map<String, Object>> sections = new ArrayList<>();
        for (IssueConclusion conclusion : context.getIssueConclusions()) {
            Map<String, Object> section = ProjectionSupport.row(context, conclusion);
            section.put("heading", ProjectionSupport.issueTitle(context, conclusion.getIssueId()));
            IssueConclusion.ConclusionType type = conclusion.getConclusionType() == null
                    ? IssueConclusion.ConclusionType.UNDETERMINED
                    : conclusion.getConclusionType();
            section.put("conclusionType", type.name());
            section.put("conclusion", conclusion.getConclusion());
            section.put("partyArguments", conclusion.getPartyArguments() == null
                    ? new java.util.LinkedHashMap<String, String>()
                    : new java.util.LinkedHashMap<>(conclusion.getPartyArguments()));
            section.put("conditions", conclusion.getConditions() == null
                    ? new ArrayList<>()
                    : new ArrayList<>(conclusion.getConditions()));
            section.put("supportingElementIds", conclusion.getSupportingElementIds());
            section.put("adverseElementIds", conclusion.getAdverseElementIds());
            section.put("unknownElementIds", conclusion.getUnknownElementIds());
            section.put("body", riskScope(type));
            sections.add(section);
        }
        CaseAnalysisResults.OpinionBlock block = new CaseAnalysisResults.OpinionBlock();
        block.setTitle("当前争点法律意见（IssueConclusion 只读投影，含待核边界）");
        block.setSections(sections);
        block.setSessionId(context.getSessionId());
        block.setIssueRevision(context.getIssueRevision());
        block.setIssueIds(ProjectionSupport.issueIds(context));
        block.setCanonicalIds(ProjectionSupport.canonicalIds(context));
        List<SourceRef> refs = ProjectionSupport.sourceRefs(context);
        block.setSourceRefs(refs);
        block.setSourceIds(ProjectionSupport.sourceIds(refs));
        results.setOpinion(block);
    }

    private static String riskScope(IssueConclusion.ConclusionType type) {
        if (type == null) {
            return "现有快照不足以确定请求状态，保持待核";
        }
        return switch (type) {
            case SUPPORTIVE -> "请求具备结构化支持；仍受已列条件和证据边界限制";
            case ADVERSE -> "请求存在结构化不利判断；不得由成果层改写为支持";
            case CONDITIONAL -> "请求仅在列明条件核实或成就后评估，存在待核风险";
            case UNDETERMINED -> "现有快照不足以确定请求状态，保持待核";
        };
    }
}
