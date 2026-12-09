package com.moonligh.caseanalysis.service.caseanalysis.projection;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;

/** Deterministic, read-only projection from the current IssueConclusion snapshot. */
public interface ResultTabProjector {
    ResultProjectionTab tab();

    void project(IssueConclusionProjectionContext context, CaseAnalysisResults results);
}
