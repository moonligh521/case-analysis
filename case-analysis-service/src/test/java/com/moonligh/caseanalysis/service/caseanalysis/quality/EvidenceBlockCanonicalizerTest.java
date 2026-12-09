package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.EvidenceMatrixRow;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import org.junit.jupiter.api.Test;

class EvidenceBlockCanonicalizerTest {

    @Test
    void movesSyntheticUploadedRowToCollectionAndRebuildsCounts() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        var evidence = results.getEvidence();
        var uploaded = new LinkedHashMap<String, Object>();
        uploaded.put("name", "采购合同.pdf");
        uploaded.put("origin", "SYSTEM_ATTACHMENT");
        var synthetic = new LinkedHashMap<String, Object>();
        synthetic.put("name", "3.2期验收关联补强材料");
        synthetic.put("purpose", "补强（已上传，已改列入已具备证据）");
        evidence.setExisting(new ArrayList<>(List.of(uploaded, synthetic)));
        evidence.setToCollect(new ArrayList<>());

        new EvidenceBlockCanonicalizer().canonicalize(results);

        assertEquals(1, evidence.getExisting().size());
        assertEquals(1, evidence.getToCollect().size());
        assertEquals(1, evidence.getExistingCount());
        assertEquals(1, evidence.getToCollectCount());
        assertEquals("TO_COLLECT", evidence.getToCollect().get(0).get("availability"));
        assertTrue(String.valueOf(evidence.getToCollect().get(0).get("purpose")).contains("待收集"));
    }

    @Test
    void projectionRowsWithSameGapRemainOneToOneByRowAndPropositionId() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        var evidence = results.getEvidence();
        evidence.setIssueRevision("7");
        EvidenceMatrixRow first = matrix("row-1", "prop-1", "ev-1");
        EvidenceMatrixRow second = matrix("row-2", "prop-2", "ev-2");
        evidence.setMatrix(List.of(first, second));
        evidence.setExisting(List.of(
                new LinkedHashMap<>(java.util.Map.of(
                        "rowId", "row-1", "propositionId", "prop-1", "evidenceId", "ev-1", "name", "证据")),
                new LinkedHashMap<>(java.util.Map.of(
                        "rowId", "row-2", "propositionId", "prop-2", "evidenceId", "ev-2", "name", "证据"))));
        evidence.setToCollect(List.of(
                new LinkedHashMap<>(java.util.Map.of(
                        "rowId", "row-1", "propositionId", "prop-1", "name", "同一缺口")),
                new LinkedHashMap<>(java.util.Map.of(
                        "rowId", "row-2", "propositionId", "prop-2", "name", "同一缺口"))));

        new EvidenceBlockCanonicalizer().canonicalize(results);

        assertEquals(2, evidence.getExisting().size());
        assertEquals(2, evidence.getToCollect().size());
        assertEquals(List.of("row-1", "row-2"), evidence.getToCollect().stream()
                .map(row -> String.valueOf(row.get("rowId"))).toList());
        assertEquals(2, evidence.getExistingCount());
        assertEquals(2, evidence.getToCollectCount());
    }

    @Test
    void rebuildsMissingProjectionAssociationWithCompleteMatrixCatalogFields() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        var evidence = results.getEvidence();
        EvidenceMatrixRow matrix = matrix("row-1", "prop-1", "ev-1");
        matrix.setSessionId("session-1");
        matrix.setRevision("7");
        matrix.setSourceRefs(List.of(
                com.moonligh.caseanalysis.service.caseanalysis.projection.EvidenceMatrixProjectorTest
                        .source("ev-1", "raw")));
        matrix.setEvidenceLocators(java.util.Map.of("ev-1", "合同.pdf:p.1"));
        matrix.setEvidenceDisplayNames(java.util.Map.of("ev-1", "采购合同"));
        evidence.setMatrix(List.of(matrix));
        evidence.setExisting(List.of());

        new EvidenceBlockCanonicalizer().canonicalize(results);

        var rebuilt = evidence.getExisting().get(0);
        assertEquals("session-1", rebuilt.get("sessionId"));
        assertEquals("7", rebuilt.get("issueRevision"));
        assertEquals("合同.pdf:p.1", rebuilt.get("locator"));
        assertEquals("采购合同", rebuilt.get("displayName"));
        assertTrue(rebuilt.get("canonicalIds") instanceof List<?>);
        assertTrue(rebuilt.get("sourceRefs") instanceof List<?>);
    }

    private static EvidenceMatrixRow matrix(String rowId, String propositionId, String evidenceId) {
        EvidenceMatrixRow row = new EvidenceMatrixRow();
        row.setRowId(rowId);
        row.setPropositionId(propositionId);
        row.setEvidenceIds(List.of(evidenceId));
        row.setGap("同一缺口");
        return row;
    }
}
