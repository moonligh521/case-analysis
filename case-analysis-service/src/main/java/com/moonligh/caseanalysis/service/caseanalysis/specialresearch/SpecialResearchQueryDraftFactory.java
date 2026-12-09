package com.moonligh.caseanalysis.service.caseanalysis.specialresearch;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.ModelAssistedQueryPlanFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 专项研究检索草案（原 ModelAssistedQueryPlanFactory 能力）。
 * 仅人工专项研究入口调用；不得出现在正常 DisputeStage 同步路径。
 */
@Component
@RequiredArgsConstructor
public class SpecialResearchQueryDraftFactory {

    public static final String NODE_CODE = "SPECIAL_RESEARCH_QUERY_DRAFT";

    private final ModelAssistedQueryPlanFactory delegate;

    public LegalRetrievalPlan draft(
            CaseAnalysisSessionDocument doc, CaseDisputeItem dispute, LegalRetrievalPlan rulePlan) {
        return delegate.revise(doc, dispute, rulePlan);
    }
}
