package com.moonligh.caseanalysis.service.caseanalysis.pipeline.result;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisResultTabEnum;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import com.moonligh.caseanalysis.service.caseanalysis.projection.ResultProjectionOrchestrator;
import com.moonligh.caseanalysis.service.caseanalysis.projection.ResultProjectionTab;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** P10 is an immutable next-question/action projection and never derives a new conclusion. */
@Component
@RequiredArgsConstructor
public class ExtendResultHandler implements ResultTabHandler {
    private final ResultProjectionOrchestrator resultProjectionOrchestrator;

    @Override
    public CaseAnalysisResultTabEnum tab() {
        return CaseAnalysisResultTabEnum.EXTEND;
    }

    @Override
    public void handle(CaseAnalysisContext ctx) {
        resultProjectionOrchestrator.projectTab(ctx, ResultProjectionTab.P10);
    }
}
