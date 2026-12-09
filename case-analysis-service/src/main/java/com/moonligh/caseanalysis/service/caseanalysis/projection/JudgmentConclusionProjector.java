package com.moonligh.caseanalysis.service.caseanalysis.projection;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import java.util.ArrayList;
import java.util.Map;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** P06 shows the frozen conclusion status and risks; it never predicts odds or amounts. */
@Component
public class JudgmentConclusionProjector implements ResultTabProjector {
    public static final Set<String> ASSERTION_FIELDS =
            Set.of("conclusion", "conditions", "claimRiskScope", "conclusionScopes");
    public static final Set<String> QUOTED_FIELDS = Set.of();
    public static final Set<String> NON_ASSERTION_FIELDS = Set.of("conclusionType");

    @Override
    public ResultProjectionTab tab() {
        return ResultProjectionTab.P06;
    }

    @Override
    public void project(IssueConclusionProjectionContext context, CaseAnalysisResults results) {
        CaseAnalysisResults.JudgmentBlock block = new CaseAnalysisResults.JudgmentBlock();
        List<String> supportive = new ArrayList<>();
        List<String> adverse = new ArrayList<>();
        List<Map<String, Object>> scopes = new ArrayList<>();
        for (IssueConclusion conclusion : context.getIssueConclusions()) {
            IssueConclusion.ConclusionType type = conclusion.getConclusionType() == null
                    ? IssueConclusion.ConclusionType.UNDETERMINED
                    : conclusion.getConclusionType();
            String prefix = ProjectionSupport.issueTitle(context, conclusion.getIssueId())
                    + " [" + type.name() + "] ";
            String text = StringUtils.hasText(conclusion.getConclusion())
                    ? conclusion.getConclusion() : "以当前结构化结论状态为准";
            if (type == IssueConclusion.ConclusionType.SUPPORTIVE) {
                supportive.add(prefix + text);
            } else if (type == IssueConclusion.ConclusionType.ADVERSE) {
                adverse.add(prefix + text);
            }
            Map<String, Object> scope = ProjectionSupport.row(context, conclusion);
            scope.put("conclusionType", type.name());
            scope.put("conclusion", text);
            scope.put("conditions", conclusion.getConditions());
            scope.put("claimRiskScope", riskScope(type));
            scopes.add(scope);
        }
        block.setNote("仅展示当前 IssueConclusion 的结论状态、条件与风险范围；不提供胜诉概率或金额预测。");
        block.setSupportingFactors(supportive);
        block.setUnfavorableFactors(adverse);
        block.setConclusionScopes(scopes);
        block.setSampleCount(0);
        block.setSampleScope("当前争点结论快照");
        block.setFilterCriteria("issueRevision=" + context.getIssueRevision());
        block.setDataGaps("未形成结构化结论的事项保持未确定，不由成果层重新推理。");
        block.setSessionId(context.getSessionId());
        block.setIssueRevision(context.getIssueRevision());
        block.setIssueIds(ProjectionSupport.issueIds(context));
        block.setCanonicalIds(ProjectionSupport.canonicalIds(context));
        List<SourceRef> refs = ProjectionSupport.sourceRefs(context);
        block.setSourceRefs(refs);
        block.setSourceIds(ProjectionSupport.sourceIds(refs));
        results.setJudgment(block);
    }

    private static String riskScope(IssueConclusion.ConclusionType type) {
        if (type == null) {
            return "现有快照不足以确定请求状态，保持待核";
        }
        return switch (type) {
            case SUPPORTIVE -> "请求具备结构化支持；仍受已列条件和证据边界限制";
            case ADVERSE -> "请求存在结构化不利判断；不得由成果层改写为支持";
            case CONDITIONAL -> "请求仅在列明条件核实或成就后评估";
            case UNDETERMINED -> "现有快照不足以确定请求状态，保持待核";
        };
    }
}
