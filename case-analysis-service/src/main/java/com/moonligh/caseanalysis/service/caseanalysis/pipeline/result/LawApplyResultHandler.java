package com.moonligh.caseanalysis.service.caseanalysis.pipeline.result;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisResultTabEnum;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import com.moonligh.caseanalysis.service.caseanalysis.projection.ResultProjectionOrchestrator;
import com.moonligh.caseanalysis.service.caseanalysis.projection.ResultProjectionTab;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** P07 is an immutable deterministic projection of verified current authority references. */
@Component
@RequiredArgsConstructor
public class LawApplyResultHandler implements ResultTabHandler {
    private final ResultProjectionOrchestrator resultProjectionOrchestrator;

    @Override
    public CaseAnalysisResultTabEnum tab() {
        return CaseAnalysisResultTabEnum.LAW;
    }

    @Override
    public void handle(CaseAnalysisContext ctx) {
        resultProjectionOrchestrator.projectTab(ctx, ResultProjectionTab.P07);
    }
}
