package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import java.util.List;
import org.junit.jupiter.api.Test;

class ElementValidatorTest {

    private final ElementValidator validator = new ElementValidator();

    @Test
    void rejectsDanglingReferences() {
        AnalysisElement element = validElement();
        element.setSupportingFactIds(List.of("MISSING-FACT"));

        assertThrows(IllegalStateException.class, () ->
                validator.requireValid(List.of(element), List.of(validProposition()), List.of(validFact())));
    }

    @Test
    void rejectsMissingSourceRefs() {
        AnalysisProposition proposition = validProposition();
        proposition.setSourceRefs(List.of());

        assertThrows(IllegalStateException.class, () ->
                validator.requireValid(List.of(validElement()), List.of(proposition), List.of(validFact())));
    }

    @Test
    void rejectsSupportedElementWithoutSupport() {
        AnalysisElement element = validElement();
        element.setSupportStatus(SupportStatus.SUPPORTED);
        element.setSupportingFactIds(List.of());
        element.setPropositionIds(List.of());

        assertThrows(IllegalStateException.class, () ->
                validator.requireValid(List.of(element), List.of(validProposition()), List.of(validFact())));
    }

    @Test
    void acceptsFullyResolvableLedger() {
        assertDoesNotThrow(() ->
                validator.requireValid(List.of(validElement()), List.of(validProposition()), List.of(validFact())));
    }

    private static CaseFact validFact() {
        CaseFact fact = new CaseFact();
        fact.setCaseFactId("F-1");
        fact.setProposition("双方签订合同");
        return fact;
    }

    private static AnalysisProposition validProposition() {
        AnalysisProposition proposition = new AnalysisProposition();
        proposition.setPropositionId("P-1");
        proposition.setText("双方签订合同");
        proposition.setStatus(SupportStatus.SUPPORTED);
        proposition.setInformationState(InformationState.MATERIAL_PROVEN);
        proposition.setSupportingFactIds(List.of("F-1"));
        proposition.setSourceRefs(List.of(source("F-1")));
        return proposition;
    }

    private static AnalysisElement validElement() {
        AnalysisElement element = new AnalysisElement();
        element.setElementId("E-1");
        element.setElementCode("CONTRACT_FORMATION");
        element.setPropositionIds(List.of("P-1"));
        element.setSupportingFactIds(List.of("F-1"));
        element.setSupportStatus(SupportStatus.SUPPORTED);
        element.setSourceRefs(List.of(source("F-1")));
        return element;
    }

    private static SourceRef source(String id) {
        return new SourceRef(null, null, null, null, id, "source", null, SourceRefType.UPSTREAM_OBJECT, id);
    }
}
