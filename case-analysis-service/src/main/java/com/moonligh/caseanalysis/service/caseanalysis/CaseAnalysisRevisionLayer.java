package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;

public enum CaseAnalysisRevisionLayer {
    INPUT {
        @Override public long current(CaseAnalysisSessionDocument doc) {
            return doc.getInputRevision() == null ? 0 : doc.getInputRevision();
        }
        @Override public void advance(CaseAnalysisSessionDocument doc) {
            doc.setInputRevision(current(doc) + 1);
        }
        @Override public void set(CaseAnalysisSessionDocument doc, long revision) {
            doc.setInputRevision(revision);
        }
    },
    FACT {
        @Override public long current(CaseAnalysisSessionDocument doc) {
            return doc.getFactRevision() == null ? 0 : doc.getFactRevision();
        }
        @Override public void advance(CaseAnalysisSessionDocument doc) {
            doc.setFactRevision(current(doc) + 1);
        }
        @Override public void set(CaseAnalysisSessionDocument doc, long revision) {
            doc.setFactRevision(revision);
        }
    },
    ISSUE {
        @Override public long current(CaseAnalysisSessionDocument doc) {
            return doc.getIssueRevision() == null ? 0 : doc.getIssueRevision();
        }
        @Override public void advance(CaseAnalysisSessionDocument doc) {
            doc.setIssueRevision(current(doc) + 1);
        }
        @Override public void set(CaseAnalysisSessionDocument doc, long revision) {
            doc.setIssueRevision(revision);
        }
    };

    public abstract long current(CaseAnalysisSessionDocument doc);
    public abstract void advance(CaseAnalysisSessionDocument doc);
    public abstract void set(CaseAnalysisSessionDocument doc, long revision);
}
