package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.service.caseanalysis.projection.EvidenceMatrixProjectorTest;
import org.junit.jupiter.api.Test;

class CaseAnalysisResultCompositeTest {

    @Test
    void productionCompositeRequiresCurrentIssueConclusionBeforeP06P10() {
        var current = EvidenceMatrixProjectorTest.document();
        assertDoesNotThrow(() -> CaseAnalysisResultComposite.validateProjectionInput(current));

        current.getIssueConclusions().get(0).setRevision("6");
        IllegalStateException stale = assertThrows(
                IllegalStateException.class,
                () -> CaseAnalysisResultComposite.validateProjectionInput(current));
        assertTrue(stale.getMessage().startsWith("STALE_RESULT:"));

        current.setIssueConclusions(java.util.List.of());
        IllegalStateException missing = assertThrows(
                IllegalStateException.class,
                () -> CaseAnalysisResultComposite.validateProjectionInput(current));
        assertTrue(missing.getMessage().startsWith("P05_NOT_READY:"));
    }

    @Test
    void safeExceptionMessageKeepsTypeWhenMessageBlank() {
        NullPointerException npe = new NullPointerException();
        assertTrue(CaseAnalysisResultComposite.safeExceptionMessage(npe)
                .contains("NullPointerException"));
        assertTrue(CaseAnalysisResultComposite.safeExceptionMessage(new IllegalStateException("x"))
                .equals("x"));
    }
}
