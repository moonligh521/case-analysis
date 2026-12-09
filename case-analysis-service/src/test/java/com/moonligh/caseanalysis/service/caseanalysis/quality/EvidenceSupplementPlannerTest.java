package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class EvidenceSupplementPlannerTest {

    @Test
    void bindsFactsPhasesOrUnresolvedReason() {
        EvidenceSupplementPlanner planner = new EvidenceSupplementPlanner();
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("sess");
        doc.setAttachmentIds(new ArrayList<>(List.of("att-1", "att-2")));
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase("2");
        phase.setConditions("验收合格后支付");
        phase.setStatus("待核");
        snap.setPaymentPhases(new ArrayList<>(List.of(phase)));
        snap.setPendingCheckItems(new ArrayList<>(List.of(
                check("PARTY_IDENTITY", "主体同一性待核"),
                check("BREACH", "催款/违约待核"),
                check("PAYMENT", "付款期待核"))));

        var first = planner.plan(doc, snap);
        assertTrue(first.created() >= 3);
        assertTrue(doc.getEvidenceSupplementTasks().stream().allMatch(t -> {
            boolean hasFact = t.getAffectedFactIds() != null && !t.getAffectedFactIds().isEmpty();
            boolean hasEv = t.getEvidenceIds() != null && !t.getEvidenceIds().isEmpty();
            boolean hasReason = t.getUnresolvedBindingReason() != null && !t.getUnresolvedBindingReason().isBlank();
            return hasFact || hasEv || hasReason;
        }));
        assertTrue(doc.getEvidenceSupplementTasks().stream()
                .filter(t -> "PAYMENT".equals(t.getCategory()))
                .anyMatch(t -> t.getAffectedPaymentPhases() != null && !t.getAffectedPaymentPhases().isEmpty()));

        var second = planner.plan(doc, snap);
        assertTrue(second.created() == 0);
        assertFalse(doc.getEvidenceSupplementTasks().isEmpty());
    }

    private static PendingCheck check(String topic, String message) {
        PendingCheck p = new PendingCheck();
        p.setCheckId("chk-" + topic);
        p.setSemanticTopic(topic);
        p.setCategory(topic);
        p.setMessage(message);
        return p;
    }
}
