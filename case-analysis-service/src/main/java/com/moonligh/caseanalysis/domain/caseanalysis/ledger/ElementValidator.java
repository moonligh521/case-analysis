package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Enforces referential integrity and prevents unsupported rows from appearing supported. */
@Component
public class ElementValidator {

    public void requireValid(
            List<AnalysisElement> elements,
            List<AnalysisProposition> propositions,
            List<CaseFact> facts) {
        List<AnalysisElement> safeElements = elements == null ? List.of() : elements;
        List<AnalysisProposition> safePropositions = propositions == null ? List.of() : propositions;
        List<CaseFact> safeFacts = facts == null ? List.of() : facts;
        Set<String> factIds = unique(
                safeFacts.stream().filter(java.util.Objects::nonNull).map(CaseFact::getCaseFactId).toList(),
                "fact");
        Set<String> propositionIds = unique(
                safePropositions.stream()
                        .filter(java.util.Objects::nonNull)
                        .map(AnalysisProposition::getPropositionId)
                        .toList(),
                "proposition");
        Set<String> elementIds = unique(
                safeElements.stream().filter(java.util.Objects::nonNull).map(AnalysisElement::getElementId).toList(),
                "element");
        Set<String> global = new HashSet<>();
        addGloballyUnique(global, factIds);
        addGloballyUnique(global, propositionIds);
        addGloballyUnique(global, elementIds);

        Set<String> evidenceIds = new HashSet<>();
        safeFacts.stream()
                .filter(java.util.Objects::nonNull)
                .map(CaseFact::getEvidenceIds)
                .filter(java.util.Objects::nonNull)
                .forEach(evidenceIds::addAll);

        for (AnalysisProposition proposition : safePropositions) {
            requireSourceRefs(proposition.getSourceRefs(), "proposition " + proposition.getPropositionId());
            requireResolved(proposition.getSupportingFactIds(), factIds, "proposition supportingFactIds");
            requireResolved(proposition.getAdverseFactIds(), factIds, "proposition adverseFactIds");
            requireResolved(proposition.getEvidenceIds(), evidenceIds, "proposition evidenceIds");
        }
        for (AnalysisElement element : safeElements) {
            requireSourceRefs(element.getSourceRefs(), "element " + element.getElementId());
            requireResolved(element.getPropositionIds(), propositionIds, "element propositionIds");
            requireResolved(element.getSupportingFactIds(), factIds, "element supportingFactIds");
            requireResolved(element.getAdverseFactIds(), factIds, "element adverseFactIds");
            requireResolved(element.getContestedFactIds(), factIds, "element contestedFactIds");
            requireResolved(element.getEvidenceIds(), evidenceIds, "element evidenceIds");
            if (element.getSupportStatus() == SupportStatus.SUPPORTED
                    && (empty(element.getSupportingFactIds()) || empty(element.getPropositionIds()))) {
                throw new IllegalStateException(
                        "SUPPORTED element requires supporting facts and propositions: " + element.getElementId());
            }
        }
    }

    private static Set<String> unique(List<String> values, String kind) {
        Set<String> out = new HashSet<>();
        for (String value : values) {
            if (value == null || value.isBlank() || !out.add(value)) {
                throw new IllegalStateException(kind + " id missing or duplicated: " + value);
            }
        }
        return out;
    }

    private static void addGloballyUnique(Set<String> global, Set<String> ids) {
        for (String id : ids) {
            if (!global.add(id)) {
                throw new IllegalStateException("global id duplicated: " + id);
            }
        }
    }

    private static void requireSourceRefs(List<SourceRef> refs, String kind) {
        if (empty(refs)) {
            throw new IllegalStateException(kind + " requires sourceRefs");
        }
        for (SourceRef ref : refs) {
            if (ref == null || ref.type() == null
                    || ref.refId() == null || ref.refId().isBlank()) {
                throw new IllegalStateException(kind + " has invalid structured sourceRef");
            }
        }
    }

    private static void requireResolved(List<String> refs, Set<String> known, String kind) {
        if (refs == null) {
            return;
        }
        for (String ref : refs) {
            if (!known.contains(ref)) {
                throw new IllegalStateException(kind + " dangling reference: " + ref);
            }
        }
    }

    private static boolean empty(List<?> values) {
        return values == null || values.isEmpty();
    }
}
