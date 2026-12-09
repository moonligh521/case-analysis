package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CaseAnalysisRepairJobService;
import java.util.List;
import org.junit.jupiter.api.Test;

class AllowedSourceIdCatalogTest {

    @Test
    void includesOrganizeFactIdsAndRetrievalHits() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setOrganize(new CaseOrganizeSnapshot());
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setEvidenceFactIds(List.of("fact-31"));
        doc.getOrganize().setPaymentPhases(List.of(phase));
        DocumentPanelItem hit = new DocumentPanelItem();
        hit.setRetrievalHitId("hit-case-run-0");
        hit.setCaseNo("(2020)京01民初1号");

        var ids = AllowedSourceIdCatalog.from(doc, List.of(), List.of(hit), null);

        assertTrue(ids.contains("fact-31"));
        assertFalse(ids.contains("retrieval:law"));
        assertTrue(ids.contains("hit-case-run-0"));
    }

    @Test
    void legacySessionDetectedWhenExecutionStatusMissing() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        assertTrue(LegacySessionSupport.isLegacyUntraceable(doc));
        doc.setExecutionStatus(CaseAnalysisRepairJobService.EXEC_IDLE);
        assertFalse(LegacySessionSupport.isLegacyUntraceable(doc));
    }

    @Test
    void tuneOrganizeCompletenessRemovesFalseMissingBlock() {
        CaseGuardResult guard = new CaseGuardResult();
        guard.getIssueItems().add(new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue(
                "FACT_COMPLETENESS_MISSING", "BLOCK", "P03", "factCompleteness.status=MISSING", "P03", "x"));
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        for (int i = 0; i < 4; i++) {
            organize.getPaymentPhases().add(new ContractPaymentPhase());
        }
        new GuardIssueNormalizer().tuneOrganizeCompleteness(guard, organize);
        assertTrue(guard.getIssueItems().isEmpty());
    }
}
