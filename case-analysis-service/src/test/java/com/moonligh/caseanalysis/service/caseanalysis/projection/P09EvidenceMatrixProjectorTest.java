package com.moonligh.caseanalysis.service.caseanalysis.projection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import java.util.Set;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class P09EvidenceMatrixProjectorTest {

    @Test
    void legacyEvidenceListsAreDerivedFromTheSameMatrixRows() {
        var doc = EvidenceMatrixProjectorTest.document();
        CaseAnalysisContext pipeline = new CaseAnalysisContext();
        pipeline.setDoc(doc);

        new ResultProjectionOrchestrator().projectTab(pipeline, ResultProjectionTab.P09);

        var block = pipeline.getResults().getEvidence();
        assertEquals(2, block.getMatrix().size());
        Set<String> matrixEvidence = block.getMatrix().stream()
                .flatMap(row -> java.util.stream.Stream.concat(
                        row.getEvidenceIds().stream(), row.getAdverseEvidenceIds().stream()))
                .collect(Collectors.toSet());
        Set<String> existingEvidence = block.getExisting().stream()
                .map(row -> String.valueOf(row.get("evidenceId")))
                .collect(Collectors.toSet());
        assertEquals(matrixEvidence, existingEvidence);
        assertTrue(block.getToCollect().stream()
                .allMatch(row -> block.getMatrix().stream().anyMatch(
                        matrix -> matrix.getPropositionId().equals(row.get("propositionId")))));
        assertEquals(block.getExisting().size(), block.getExistingCount());
        assertEquals(block.getToCollect().size(), block.getToCollectCount());
        assertEquals(doc.getEvidenceMatrix(), block.getMatrix());
    }

    @Test
    void sharedEvidenceKeepsOneCompleteAssociationPerMatrixRow() {
        var doc = EvidenceMatrixProjectorTest.document();
        doc.getOrganize().getPropositions().get(1).setEvidenceIds(List.of("ev-support"));
        CaseAnalysisContext pipeline = new CaseAnalysisContext();
        pipeline.setDoc(doc);

        new ResultProjectionOrchestrator().projectTab(pipeline, ResultProjectionTab.P09);

        var associations = pipeline.getResults().getEvidence().getExisting().stream()
                .filter(row -> "ev-support".equals(row.get("evidenceId"))).toList();
        assertEquals(2, associations.size());
        assertEquals(Set.of("prop-strong", "prop-weak"), associations.stream()
                .map(row -> String.valueOf(row.get("propositionId"))).collect(Collectors.toSet()));
        assertTrue(associations.stream().allMatch(row ->
                "session-1".equals(row.get("sessionId"))
                        && "7".equals(row.get("issueRevision"))
                        && row.get("canonicalIds") instanceof List<?>
                        && row.get("sourceRefs") instanceof List<?>
                        && "合同.pdf:p.1".equals(row.get("locator"))
                        && "证据-ev-support".equals(row.get("displayName"))));
    }
}
