package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisNextStepAction;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.RevisionLayer;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import org.springframework.stereotype.Component;

@Component
public class CaseAnalysisSessionRevisionService {

    public long current(CaseAnalysisSessionDocument doc, CaseAnalysisNextStepAction action) {
        return current(doc, layerFor(action));
    }

    public long current(CaseAnalysisSessionDocument doc, RevisionLayer layer) {
        if (doc == null || layer == null) {
            return 0L;
        }
        return switch (layer) {
            case INPUT -> value(doc.getInputRevision());
            case FACT -> value(doc.getFactRevision());
            case ISSUE -> value(doc.getIssueRevision());
        };
    }

    public void advance(CaseAnalysisSessionDocument doc, RevisionLayer layer) {
        if (doc == null || layer == null) {
            return;
        }
        switch (layer) {
            case INPUT -> {
                doc.setInputRevision(value(doc.getInputRevision()) + 1);
                doc.setFactRevision(value(doc.getFactRevision()) + 1);
                doc.setIssueRevision(value(doc.getIssueRevision()) + 1);
            }
            case FACT -> {
                doc.setFactRevision(value(doc.getFactRevision()) + 1);
                doc.setIssueRevision(value(doc.getIssueRevision()) + 1);
            }
            case ISSUE -> doc.setIssueRevision(value(doc.getIssueRevision()) + 1);
        }
    }

    public static RevisionLayer layerFor(CaseAnalysisNextStepAction action) {
        if (action == null) {
            throw new IllegalArgumentException("action 不能为空");
        }
        return switch (action) {
            case STEP1_NEXT -> RevisionLayer.INPUT;
            case STEP2_NEXT -> RevisionLayer.FACT;
            case STEP3_NEXT -> RevisionLayer.ISSUE;
        };
    }

    private static long value(Long revision) {
        return revision == null ? 0L : revision;
    }
}
