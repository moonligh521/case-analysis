package com.moonligh.caseanalysis.service.caseanalysis;

import static org.assertj.core.api.Assertions.assertThat;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ResultTabMeta;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisResultVersionSupport.PromoteDecision;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CaseAnalysisResultVersionSupportTest {

    @Test
    void promoteWhenAllCompletedOrNoData() {
        Map<String, ResultTabMeta> meta = allCompleted();
        meta.get("lawApply").setStatus("NO_DATA");
        assertThat(CaseAnalysisResultVersionSupport.isPromotable(meta)).isTrue();
    }

    @Test
    void hasPublishedResultsFalseWhenAllFailedOrGenerating() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setResults(new CaseAnalysisResults());
        doc.setResultVersion(1);

        Map<String, ResultTabMeta> allFailed = allCompleted();
        allFailed.values().forEach(m -> m.setStatus("FAILED"));
        doc.setResultsMeta(allFailed);
        assertThat(CaseAnalysisResultVersionSupport.hasPublishedResults(doc)).isFalse();

        Map<String, ResultTabMeta> allGenerating = allCompleted();
        allGenerating.values().forEach(m -> m.setStatus("GENERATING"));
        doc.setResultsMeta(allGenerating);
        assertThat(CaseAnalysisResultVersionSupport.hasPublishedResults(doc)).isFalse();
    }

    @Test
    void hasPublishedResultsTrueWhenAnyCompletedOrNoData() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setResults(new CaseAnalysisResults());
        doc.setResultVersion(1);
        Map<String, ResultTabMeta> meta = allCompleted();
        meta.get("opinion").setStatus("FAILED");
        doc.setResultsMeta(meta);
        assertThat(CaseAnalysisResultVersionSupport.hasPublishedResults(doc)).isTrue();

        meta.get("judgment").setStatus("NO_DATA");
        meta.get("lawApply").setStatus("FAILED");
        doc.setResultsMeta(meta);
        assertThat(CaseAnalysisResultVersionSupport.hasPublishedResults(doc)).isTrue();
    }

    @Test
    void notPromotableWhenAnyFailed() {
        Map<String, ResultTabMeta> meta = allCompleted();
        meta.get("opinion").setStatus("FAILED");
        assertThat(CaseAnalysisResultVersionSupport.isPromotable(meta)).isFalse();
    }

    @Test
    void applyPromoteSwapsPendingToCurrent() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setResultVersion(1);
        CaseAnalysisResults current = new CaseAnalysisResults();
        current.getOpinion().setTitle("old");
        doc.setResults(current);

        CaseAnalysisResults pending = new CaseAnalysisResults();
        pending.getOpinion().setTitle("new");
        doc.setPendingResults(pending);
        doc.setPendingResultVersion(2);
        doc.setPendingResultsMeta(allCompleted());

        PromoteDecision decision = CaseAnalysisResultVersionSupport.evaluateAndApply(doc);

        assertThat(decision).isEqualTo(PromoteDecision.PROMOTE);
        assertThat(doc.getResultVersion()).isEqualTo(2);
        assertThat(doc.getResults().getOpinion().getTitle()).isEqualTo("new");
        assertThat(doc.getPendingResults()).isNull();
        assertThat(doc.getPendingResultVersion()).isNull();
        assertThat(doc.getPreviousResults().getOpinion().getTitle()).isEqualTo("old");
    }

    @Test
    void applyKeepOldDiscardsPending() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setResultVersion(1);
        CaseAnalysisResults current = new CaseAnalysisResults();
        current.getOpinion().setTitle("old");
        doc.setResults(current);

        CaseAnalysisResults pending = new CaseAnalysisResults();
        pending.getOpinion().setTitle("new");
        doc.setPendingResults(pending);
        doc.setPendingResultVersion(2);
        Map<String, ResultTabMeta> meta = allCompleted();
        meta.get("opinion").setStatus("FAILED");
        doc.setPendingResultsMeta(meta);

        PromoteDecision decision = CaseAnalysisResultVersionSupport.evaluateAndApply(doc);

        assertThat(decision).isEqualTo(PromoteDecision.KEEP_OLD);
        assertThat(doc.getResultVersion()).isEqualTo(1);
        assertThat(doc.getResults().getOpinion().getTitle()).isEqualTo("old");
        assertThat(doc.getPendingResults()).isNull();
        assertThat(doc.getPendingResultVersion()).isNull();
        assertThat(doc.getResultsPromoteMessage())
                .isEqualTo(CaseAnalysisResultVersionSupport.KEEP_OLD_MESSAGE);
    }

    @Test
    void projectedJudgmentScopesAreNotNoDataEvenWithoutCaseHits() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getJudgment().setConclusionScopes(java.util.List.of(java.util.Map.of(
                "issueId", "issue-1", "conclusionType", "UNDETERMINED")));
        Map<String, ResultTabMeta> meta = allCompleted();
        CaseAnalysisResultVersionSupport.finalizeTabMeta(
                meta, true, true, java.util.Map.of(), null, java.util.Map.of(), results);
        assertThat(meta.get("judgment").getStatus()).isEqualTo("COMPLETED");
    }

    @Test
    void p11ReauditCreatesNewVersionAndKeepsPublishedSnapshotImmutable() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setResultVersion(4);
        CaseAnalysisResults published = new CaseAnalysisResults();
        published.getOpinion().setTitle("published-v4");
        doc.setResults(published);

        CaseAnalysisResultVersionSupport.promoteAuditOnlyVersion(doc);
        doc.getResults().getOpinion().setTitle("current-v5");

        assertThat(doc.getResultVersion()).isEqualTo(5);
        assertThat(doc.getPreviousResults().getOpinion().getTitle()).isEqualTo("published-v4");
        assertThat(doc.getResults()).isNotSameAs(doc.getPreviousResults());
    }

    private static Map<String, ResultTabMeta> allCompleted() {
        Map<String, ResultTabMeta> meta = new LinkedHashMap<>();
        for (String key : CaseAnalysisResultVersionSupport.TAB_KEYS) {
            ResultTabMeta m = new ResultTabMeta();
            m.setStatus("COMPLETED");
            meta.put(key, m);
        }
        return meta;
    }
}
