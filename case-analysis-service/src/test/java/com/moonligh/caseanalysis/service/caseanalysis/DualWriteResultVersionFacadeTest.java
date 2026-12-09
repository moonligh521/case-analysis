package com.moonligh.caseanalysis.service.caseanalysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.analysis.InMemoryCaseResultVersionService;
import com.moonligh.caseanalysis.analysis.P11FailClosedPolicy;
import com.moonligh.caseanalysis.analysis.PublishDecision;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ResultTabMeta;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisResultVersionSupport.PromoteDecision;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DualWriteResultVersionFacadeTest {

    private InMemoryCaseResultVersionService versions;
    private DualWriteResultVersionFacade facade;

    @BeforeEach
    void setUp() {
        versions = new InMemoryCaseResultVersionService();
        facade = new DualWriteResultVersionFacade(versions);
    }

    @Test
    void firstRunPublishesVersionTableWhenAllTabsPass() {
        CaseAnalysisSessionDocument doc = firstRunDoc("sess-1", allCompleted());

        PromoteDecision decision = facade.evaluateAndApply(doc);

        assertThat(decision).isEqualTo(PromoteDecision.PROMOTE);
        assertEquals(1, versions.currentVersion("sess-1"));
        assertEquals("PUBLISHED", versions.findPublishedVersion("sess-1").orElseThrow().status());
    }

    @Test
    void failedRerunKeepsOldPublishedAndSnapshotKeepOldMessage() {
        publishFirstRun("sess-1");
        CaseAnalysisSessionDocument doc = rerunDoc("sess-1", failedOpinion());

        PromoteDecision decision = facade.evaluateAndApply(doc);

        assertThat(decision).isEqualTo(PromoteDecision.KEEP_OLD);
        assertThat(doc.getResultVersion()).isEqualTo(1);
        assertThat(doc.getResults().getOpinion().getTitle()).isEqualTo("old");
        assertThat(doc.getResultsPromoteMessage())
                .isEqualTo(CaseAnalysisResultVersionSupport.KEEP_OLD_MESSAGE);
        assertEquals(1, versions.currentVersion("sess-1"));
        assertEquals("old-opinion", versions.tab("sess-1", 1, "opinion").orElseThrow().outputRef());
        assertEquals("CANDIDATE", versions.findVersion("sess-1", 2).orElseThrow().status());
    }

    @Test
    void blockedCandidateDoesNotReplacePublishedVersionTable() {
        publishFirstRun("sess-1");
        Map<String, ResultTabMeta> meta = allCompleted();
        meta.get("opinion").setStatus(CaseAnalysisResultVersionSupport.STATUS_BLOCKED);
        CaseAnalysisSessionDocument doc = rerunDoc("sess-1", meta);

        PromoteDecision snapshot = facade.evaluateAndApply(doc);

        assertThat(snapshot).isEqualTo(PromoteDecision.PROMOTE);
        assertEquals(1, versions.currentVersion("sess-1"));
        assertEquals(P11FailClosedPolicy.BLOCKED, versions.findVersion("sess-1", 2).orElseThrow().status());
        assertEquals(PublishDecision.BLOCKED, versions.evaluate("sess-1", 2));
    }

    @Test
    void targetedRegenReplacesOnlyThatTab() {
        publishFirstRun("sess-1");
        CaseAnalysisSessionDocument doc = singleTabDoc("sess-1", "evidence", "COMPLETED", "evidence-v2");

        PromoteDecision decision = facade.applySingleTab(doc, "evidence");

        assertThat(decision).isEqualTo(PromoteDecision.PROMOTE);
        assertEquals("evidence-v2", versions.tab("sess-1", 1, "evidence").orElseThrow().outputRef());
        assertEquals("old-opinion", versions.tab("sess-1", 1, "opinion").orElseThrow().outputRef());
        assertEquals("fact-v1", versions.findPublishedVersion("sess-1").orElseThrow().sourceFactRevision());
    }

    @Test
    void targetedFailureLeavesOtherTabsUntouched() {
        publishFirstRun("sess-1");
        CaseAnalysisSessionDocument doc = singleTabDoc("sess-1", "opinion", "FAILED", "hijack");

        PromoteDecision decision = facade.applySingleTab(doc, "opinion");

        assertThat(decision).isEqualTo(PromoteDecision.KEEP_OLD);
        assertEquals("old-opinion", versions.tab("sess-1", 1, "opinion").orElseThrow().outputRef());
        assertEquals("old-evidence", versions.tab("sess-1", 1, "evidence").orElseThrow().outputRef());
    }

    @Test
    void nullVersionServiceStillWritesSnapshot() {
        DualWriteResultVersionFacade snapshotOnly = new DualWriteResultVersionFacade(null);
        CaseAnalysisSessionDocument doc = firstRunDoc("sess-1", allCompleted());
        assertThat(snapshotOnly.evaluateAndApply(doc)).isEqualTo(PromoteDecision.PROMOTE);
        assertThat(doc.getResultVersion()).isEqualTo(1);
    }

    private void publishFirstRun(String sessionId) {
        CaseAnalysisSessionDocument doc = firstRunDoc(sessionId, allCompleted());
        doc.getResults().getOpinion().setTitle("old");
        for (String key : CaseAnalysisResultVersionSupport.TAB_KEYS) {
            doc.getResultsMeta().get(key).setRevisionId("old-" + key);
        }
        facade.evaluateAndApply(doc);
    }

    private static CaseAnalysisSessionDocument firstRunDoc(String sessionId, Map<String, ResultTabMeta> meta) {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId(sessionId);
        doc.setResultVersion(1);
        doc.setResults(new CaseAnalysisResults());
        doc.setResultsMeta(meta);
        return doc;
    }

    private static CaseAnalysisSessionDocument rerunDoc(String sessionId, Map<String, ResultTabMeta> pendingMeta) {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId(sessionId);
        doc.setResultVersion(1);
        CaseAnalysisResults current = new CaseAnalysisResults();
        current.getOpinion().setTitle("old");
        doc.setResults(current);
        CaseAnalysisResults pending = new CaseAnalysisResults();
        pending.getOpinion().setTitle("new");
        doc.setPendingResults(pending);
        doc.setPendingResultVersion(2);
        doc.setPendingResultsMeta(pendingMeta);
        return doc;
    }

    private static CaseAnalysisSessionDocument singleTabDoc(
            String sessionId, String tabKey, String status, String revisionId) {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId(sessionId);
        doc.setResultVersion(1);
        CaseAnalysisResults current = new CaseAnalysisResults();
        current.getOpinion().setTitle("old");
        doc.setResults(current);
        CaseAnalysisResults pending = new CaseAnalysisResults();
        pending.getOpinion().setTitle("new");
        doc.setPendingResults(pending);
        Map<String, ResultTabMeta> pendingMeta = new LinkedHashMap<>();
        ResultTabMeta tab = new ResultTabMeta();
        tab.setStatus(status);
        tab.setRevisionId(revisionId);
        pendingMeta.put(tabKey, tab);
        doc.setPendingResultsMeta(pendingMeta);
        return doc;
    }

    private static Map<String, ResultTabMeta> allCompleted() {
        Map<String, ResultTabMeta> meta = new LinkedHashMap<>();
        for (String key : CaseAnalysisResultVersionSupport.TAB_KEYS) {
            ResultTabMeta tab = new ResultTabMeta();
            tab.setStatus(CaseAnalysisResultVersionSupport.STATUS_COMPLETED);
            tab.setRevisionId("old-" + key);
            meta.put(key, tab);
        }
        return meta;
    }

    private static Map<String, ResultTabMeta> failedOpinion() {
        Map<String, ResultTabMeta> meta = allCompleted();
        meta.get("opinion").setStatus(CaseAnalysisResultVersionSupport.STATUS_FAILED);
        meta.get("opinion").setRevisionId("new-opinion");
        return meta;
    }
}
