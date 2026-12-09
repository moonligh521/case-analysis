package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PartyResolution;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PartyIdentityVerificationTask;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.PartyVerificationStatus;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class P03ReadinessGateTest {

    private final P03ReadinessGate gate = new P03ReadinessGate();

    @Test
    void partyIdentityPendingBlocksDownstream() {
        CaseOrganizeSnapshot snap = readySnap();
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        PartyResolution pr = new PartyResolution();
        pr.setCanonicalName("合肥某公司");
        pr.setStatus("PENDING_VERIFY");
        doc.setPartyResolutions(new ArrayList<>(List.of(pr)));

        P03ReadinessGate.Readiness r = gate.evaluate(snap, doc);
        assertTrue(r.canRunDownstream());
        assertEquals("READY_WITH_RISK", r.reasonCode());

        gate.apply(snap, doc, r);
        assertEquals(Boolean.TRUE, snap.getCanRunDownstream());
    }

    @Test
    void readyWhenNoPendingIdentityAndPaymentComplete() {
        CaseOrganizeSnapshot snap = readySnap();
        P03ReadinessGate.Readiness r = gate.evaluate(snap, null);
        assertTrue(r.canRunDownstream());
        assertEquals("READY", r.reasonCode());
    }

    @Test
    void unsupportedCanonicalElementIsAQuestionNotFinalP03Conclusion() {
        CaseOrganizeSnapshot snap = readySnap();
        AnalysisElement element = new AnalysisElement();
        element.setElementCode("PAYMENT_DUE");
        element.setSupportStatus(SupportStatus.UNSUPPORTED);
        element.setMissingFactQuestions(List.of("请补充付款条件成就及付款期限届满依据。"));
        snap.setElements(List.of(element));

        P03ReadinessGate.Readiness readiness = gate.evaluate(snap, null);

        assertTrue(readiness.canRunDownstream());
        assertEquals("READY", readiness.reasonCode());
    }

    @Test
    void pendingManualTaskBlocksButVerifiedTaskDoesNot() {
        CaseOrganizeSnapshot snap = readySnap();
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        PartyIdentityVerificationTask task = new PartyIdentityVerificationTask();
        task.setStatus(PartyVerificationStatus.PENDING_MANUAL);
        doc.setPartyIdentityTasks(new ArrayList<>(List.of(task)));

        assertEquals("READY_WITH_RISK", gate.evaluate(snap, doc).reasonCode());

        task.setStatus(PartyVerificationStatus.VERIFIED_DIFFERENT);
        assertEquals("READY", gate.evaluate(snap, doc).reasonCode());
    }

    @Test
    void qualityFailNeverReady() {
        CaseOrganizeSnapshot snap = readySnap();
        P03ReadinessGate.QualitySignals q =
                new P03ReadinessGate.QualitySignals(false, 84, 0, List.of(), "COMPLETE");
        P03ReadinessGate.Readiness r = gate.evaluate(snap, null, q);
        assertTrue(r.canRunDownstream());
        assertEquals("READY_WITH_RISK", r.reasonCode());
    }

    @Test
    void missingBreachBlocksReady() {
        CaseOrganizeSnapshot snap = readySnap();
        P03ReadinessGate.QualitySignals q = P03ReadinessGate.QualitySignals.fromMeta(Map.of(
                "qualityPassed", true,
                "qualityScore", 90,
                "partyDefectCount", 0,
                "missingFactKeys", List.of("BREACH"),
                "factCompleteness", "PARTIAL"));
        P03ReadinessGate.Readiness r = gate.evaluate(snap, null, q);
        assertTrue(r.canRunDownstream());
        assertEquals("READY_WITH_RISK", r.reasonCode());
    }

    @Test
    void partyDefectCountBlocksEvenWithoutTask() {
        CaseOrganizeSnapshot snap = readySnap();
        P03ReadinessGate.QualitySignals q =
                new P03ReadinessGate.QualitySignals(true, 90, 1, List.of(), "COMPLETE");
        assertEquals("READY_WITH_RISK", gate.evaluate(snap, null, q).reasonCode());
    }

    private static CaseOrganizeSnapshot readySnap() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        ContractPaymentPhase p = new ContractPaymentPhase();
        p.setPhase("1");
        p.setRatio("30%");
        p.setConditions("验收合格后支付");
        snap.setPaymentPhases(new ArrayList<>(List.of(p)));
        snap.setPendingCheckItems(new ArrayList<>());
        return snap;
    }
}
