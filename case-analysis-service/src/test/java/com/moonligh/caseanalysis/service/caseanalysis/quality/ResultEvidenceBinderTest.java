package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ResultEvidenceBinderTest {
    @Test
    void removesSnapshotExternalSourceAndCaseNumberFromPublishedResult() {
        EvidenceRef ref = new EvidenceRef();
        ref.setEvidenceId("hit-case-1"); ref.setType("CASE"); ref.setStatus("VERIFIED");
        EvidenceSnapshot snapshot = new EvidenceSnapshot(); snapshot.setEvidence(List.of(ref));
        DocumentPanelItem hit = new DocumentPanelItem(); hit.setRetrievalHitId("hit-case-1"); hit.setCaseNo("(2020)沪01民终1号");
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getOpinion().setSourceIds(new java.util.ArrayList<>(List.of("hit-case-1", "model-invented")));
        java.util.Map<String, Object> section = new java.util.LinkedHashMap<>();
        section.put("text", "参照(2017)沪0110民初5051号处理");
        results.getOpinion().setSections(new java.util.ArrayList<>(List.of(section)));

        List<String> violations = ResultEvidenceBinder.bind(results, snapshot, List.of(), List.of(hit));

        assertEquals(List.of("hit-case-1"), results.getOpinion().getSourceIds());
        assertTrue(String.valueOf(results.getOpinion().getSections().get(0).get("text")).contains("未核验案例已移除"));
        assertFalse(violations.isEmpty());
    }

    @Test
    void scrubUnverifiedCaseNumbersCleansJudgmentOpinionWithoutTouchingSourceIds() {
        DocumentPanelItem hit = new DocumentPanelItem();
        hit.setRetrievalHitId("hit-1");
        hit.setCaseNo("(2020)沪01民终1号");
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getJudgment().setSourceIds(new java.util.ArrayList<>(List.of("hit-1", "keep-me")));
        java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("caseNo", "(2020)沪01民终1号");
        row.put("opinion", "对照(2099)虚构9999号。另见(2020)沪01民终1号");
        results.getJudgment().setSimilarCases(new java.util.ArrayList<>(List.of(row)));

        List<String> violations = ResultEvidenceBinder.scrubUnverifiedCaseNumbers(results, List.of(hit));

        assertEquals(List.of("hit-1", "keep-me"), results.getJudgment().getSourceIds());
        String opinion = String.valueOf(results.getJudgment().getSimilarCases().get(0).get("opinion"));
        assertTrue(opinion.contains("未核验案例已移除"));
        assertTrue(opinion.contains("(2020)沪01民终1号"));
        assertFalse(opinion.contains("2099"));
        assertFalse(violations.isEmpty());
    }

    @Test
    void currentProjectionKeepsVerifiedAuthorityAndNeverAppendsHits() {
        EvidenceSnapshot snapshot = new EvidenceSnapshot();
        snapshot.setEvidence(List.of());
        AuthorityRef authority = new AuthorityRef();
        authority.setRetrievalHitId("authority-current");
        authority.setValidationStatus(AuthorityRef.ValidationStatus.VERIFIED);
        authority.setSessionId("s");
        authority.setRevision("7");
        DocumentPanelItem unrelated = DocumentPanelItem.statute("其他法", "第一条", "全文", "说明");
        unrelated.setRetrievalHitId("hit-unrelated");
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getLawApply().setIssueRevision("7");
        results.getLawApply().setSourceIds(new java.util.ArrayList<>(List.of("authority-current")));
        results.getLawApply().setStatutes(new java.util.ArrayList<>(List.of(
                new java.util.LinkedHashMap<>(Map.of(
                        "retrievalHitId", "authority-current",
                        "canonicalIds", List.of("authority-current"))))));

        List<String> violations = ResultEvidenceBinder.bind(
                results, snapshot, List.of(unrelated), List.of(), List.of(authority), "s", "7", true);

        assertTrue(violations.isEmpty());
        assertEquals(List.of("authority-current"), results.getLawApply().getSourceIds());
        assertEquals(1, results.getLawApply().getStatutes().size());
        assertEquals("authority-current", results.getLawApply().getStatutes().get(0).get("retrievalHitId"));
    }
}
