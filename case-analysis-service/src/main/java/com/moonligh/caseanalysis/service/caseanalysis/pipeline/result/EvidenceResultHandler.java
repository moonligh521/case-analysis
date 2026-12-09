package com.moonligh.caseanalysis.service.caseanalysis.pipeline.result;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisResultTabEnum;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import com.moonligh.caseanalysis.service.caseanalysis.projection.ResultProjectionOrchestrator;
import com.moonligh.caseanalysis.service.caseanalysis.projection.ResultProjectionTab;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** P09 is an immutable deterministic projection of the current IssueConclusion snapshot. */
@Component
@RequiredArgsConstructor
public class EvidenceResultHandler implements ResultTabHandler {
    private final ResultProjectionOrchestrator resultProjectionOrchestrator;

    @Override
    public CaseAnalysisResultTabEnum tab() {
        return CaseAnalysisResultTabEnum.EVIDENCE;
    }

    @Override
    public void handle(CaseAnalysisContext ctx) {
        resultProjectionOrchestrator.projectTab(ctx, ResultProjectionTab.P09);
    }
}
