package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.AdmissionStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.EvidenceAvailability;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.FactClosureState;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.PartyVerificationStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactClosure;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PartyIdentityVerificationTask;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.List;
import org.junit.jupiter.api.Test;

class P03ReadyWithRiskTest {

    @Test
    void pendingPartyAndMissingMaterialsDoNotBlockPipeline() {
        P03AdmissionDecider decider = new P03AdmissionDecider();
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        PartyIdentityVerificationTask task = new PartyIdentityVerificationTask();
        task.setStatus(PartyVerificationStatus.PENDING_MANUAL);
        doc.setPartyIdentityTasks(List.of(task));
        List<FactClosure> closures = List.of(FactClosure.builder()
                .factKey("PRICE")
                .state(FactClosureState.MISSING)
                .requiredForAdmission(true)
                .minAcceptableState("PROVEN")
                .availability(EvidenceAvailability.MATERIAL_NOT_PROVIDED)
                .build());

        var decision = decider.decide(new CaseOrganizeSnapshot(), doc, closures);
        assertEquals(AdmissionStatus.READY_WITH_RISK, decision.getStatus());
        assertTrue(decision.isCanRunFullPipeline());
        assertTrue(decision.isCanRunDiagnosticPipeline());
        assertEquals("READY_WITH_RISK", decision.getReadinessCode());
    }

    @Test
    void readinessGateAllowsDownstreamWithRisk() {
        P03ReadinessGate gate = new P03ReadinessGate();
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        P03ReadinessGate.QualitySignals q = new P03ReadinessGate.QualitySignals(
                false, 70, 1, List.of("BREACH"), "PARTIAL");
        P03ReadinessGate.Readiness r = gate.evaluate(snap, null, q);
        assertTrue(r.canRunDownstream());
        assertEquals("READY_WITH_RISK", r.reasonCode());
    }
}
