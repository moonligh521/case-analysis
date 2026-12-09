package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisProposition;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseElementSlot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.List;
import org.junit.jupiter.api.Test;

class RuleBasedQueryPlanFactoryCanonicalTest {

    @Test
    void canonicalFactReferencesOverrideLegacySlotReferences() {
        AnalysisProposition proposition = new AnalysisProposition();
        proposition.setPropositionId("P-1");
        proposition.setStatus(SupportStatus.SUPPORTED);
        proposition.setSupportingFactIds(List.of("CF-CANONICAL"));
        AnalysisElement element = new AnalysisElement();
        element.setSupportStatus(SupportStatus.SUPPORTED);
        element.setPropositionIds(List.of("P-1"));
        element.setSupportingFactIds(List.of("CF-CANONICAL"));
        CaseElementSlot stale = new CaseElementSlot();
        stale.setStatus("CONFIRMED");
        stale.setFactRefs(List.of("CF-LEGACY"));
        CaseOrganizeSnapshot snapshot = new CaseOrganizeSnapshot();
        snapshot.setPropositions(List.of(proposition));
        snapshot.setElements(List.of(element));
        snapshot.setElementSlots(List.of(stale));
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setOrganize(snapshot);

        assertEquals(List.of("CF-CANONICAL"), RuleBasedQueryPlanFactory.confirmedFactRefs(doc));
    }

    @Test
    void legacySlotReferencesAreNeverUsedAsAuthority() {
        CaseElementSlot legacy = new CaseElementSlot();
        legacy.setStatus("CONFIRMED");
        legacy.setFactRefs(List.of("CF-LEGACY"));
        CaseOrganizeSnapshot snapshot = new CaseOrganizeSnapshot();
        snapshot.setElementSlots(List.of(legacy));
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setOrganize(snapshot);

        assertEquals(List.of(), RuleBasedQueryPlanFactory.confirmedFactRefs(doc));
    }
}
