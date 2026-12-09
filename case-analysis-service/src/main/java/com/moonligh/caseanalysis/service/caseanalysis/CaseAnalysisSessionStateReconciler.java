package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;

@FunctionalInterface
public interface CaseAnalysisSessionStateReconciler {

    void reconcile(CaseAnalysisSessionDocument doc);
}
