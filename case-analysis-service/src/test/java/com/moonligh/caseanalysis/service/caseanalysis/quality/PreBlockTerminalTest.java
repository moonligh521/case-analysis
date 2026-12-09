package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.PartyVerificationStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PartyIdentityVerificationTask;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PreBlockTerminalTest {

    @Test
    void applyWritesRootTerminalFields() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        PartyIdentityVerificationTask task = new PartyIdentityVerificationTask();
        task.setTaskId("t1");
        task.setStatus(PartyVerificationStatus.PENDING_MANUAL);
        doc.setPartyIdentityTasks(new ArrayList<>(List.of(task)));

        PreBlockTerminal.apply(doc, "MANUAL_VERIFY_REQUIRED");

        assertEquals("MANUAL_VERIFY_REQUIRED", doc.getBlockedCode());
        assertEquals("P03", doc.getBlockedNode());
        assertEquals("MANUAL_VERIFY_REQUIRED", doc.getTerminalStatus());
        assertFalse(Boolean.TRUE.equals(doc.getPublishable()));
        assertEquals(List.of("t1"), doc.getManualTaskIds());
    }

    @Test
    void clearIfReadyRemovesPreBlock() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        PreBlockTerminal.apply(doc, "EVIDENCE_REQUIRED");
        PreBlockTerminal.clearIfReady(doc);
        assertNull(doc.getBlockedCode());
        assertNull(doc.getTerminalStatus());
    }
}
