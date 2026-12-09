package com.moonligh.caseanalysis.service.caseanalysis.projection;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisProposition;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.EvidenceMatrixRow;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.Getter;
import org.springframework.util.StringUtils;

/**
 * Closed input for P06-P10. It deliberately has no sync, organize text, attachment
 * bodies, retrieval bodies, or model prompt payload.
 */
@Getter
public final class IssueConclusionProjectionContext {
    private final String sessionId;
    private final String issueRevision;
    private final List<AnalysisIssue> issues;
    private final List<IssueConclusion> issueConclusions;
    private final List<AuthorityRef> verifiedAuthorityRefs;
    private final List<AnalysisProposition> propositions;
    private final List<AnalysisElement> elements;
    private final List<EvidenceRef> evidence;
    private List<EvidenceMatrixRow> evidenceMatrix = List.of();

    private IssueConclusionProjectionContext(
            String sessionId,
            String issueRevision,
            List<AnalysisIssue> issues,
            List<IssueConclusion> issueConclusions,
            List<AuthorityRef> verifiedAuthorityRefs,
            List<AnalysisProposition> propositions,
            List<AnalysisElement> elements,
            List<EvidenceRef> evidence) {
        this.sessionId = sessionId;
        this.issueRevision = issueRevision;
        this.issues = List.copyOf(issues);
        this.issueConclusions = List.copyOf(issueConclusions);
        this.verifiedAuthorityRefs = List.copyOf(verifiedAuthorityRefs);
        this.propositions = List.copyOf(propositions);
        this.elements = List.copyOf(elements);
        this.evidence = List.copyOf(evidence);
    }

    public static IssueConclusionProjectionContext from(CaseAnalysisSessionDocument doc) {
        Validation validation = validate(doc, true);
        if (validation.readiness() != Readiness.READY) {
            throw new IllegalStateException(validation.readiness().name() + ": " + validation.message());
        }
        String sessionId = doc.getSessionId();
        String issueRevision = String.valueOf(doc.getIssueRevision());
        var organize = doc.getOrganize();
        List<AnalysisIssue> issues = doc.getAnalysisIssues().stream().map(IssueConclusionProjectionContext::copy).toList();
        List<IssueConclusion> conclusions =
                doc.getIssueConclusions().stream().map(IssueConclusionProjectionContext::copy).toList();
        List<AuthorityRef> verified = doc.getAuthorityRefs().stream()
                .filter(ref -> ref != null && ref.getValidationStatus() == AuthorityRef.ValidationStatus.VERIFIED)
                .map(IssueConclusionProjectionContext::copy)
                .toList();
        List<AnalysisProposition> propositions =
                organize.getPropositions().stream().map(IssueConclusionProjectionContext::copy).toList();
        List<AnalysisElement> elements =
                organize.getElements().stream().map(IssueConclusionProjectionContext::copy).toList();
        List<EvidenceRef> evidence = doc.getEvidenceSnapshot() == null
                || doc.getEvidenceSnapshot().getEvidence() == null
                ? List.of()
                : doc.getEvidenceSnapshot().getEvidence().stream()
                        .filter(java.util.Objects::nonNull)
                        .map(IssueConclusionProjectionContext::copy)
                        .toList();
        return new IssueConclusionProjectionContext(
                sessionId, issueRevision, issues, conclusions, verified, propositions, elements, evidence);
    }

    public void setEvidenceMatrix(List<EvidenceMatrixRow> rows) {
        this.evidenceMatrix = rows == null ? List.of() : List.copyOf(rows);
    }

    public enum Readiness { READY, P05_NOT_READY, STALE_RESULT }

    public static Readiness readiness(CaseAnalysisSessionDocument doc) {
        return validate(doc, true).readiness();
    }

    public static Readiness preflightReadiness(CaseAnalysisSessionDocument doc) {
        return validate(doc, false).readiness();
    }

    public static String readinessMessage(CaseAnalysisSessionDocument doc) {
        return validate(doc, true).message();
    }

    public static String preflightReadinessMessage(CaseAnalysisSessionDocument doc) {
        return validate(doc, false).message();
    }

    private record Validation(Readiness readiness, String message) {}

    private static Validation validate(CaseAnalysisSessionDocument doc, boolean requireEvidenceSnapshot) {
        if (doc == null || !StringUtils.hasText(doc.getSessionId())
                || doc.getIssueRevision() == null
                || doc.getIssueConclusions() == null
                || doc.getIssueConclusions().isEmpty()) {
            return new Validation(Readiness.P05_NOT_READY, "missing IssueConclusion snapshot");
        }
        String issueRevision = String.valueOf(doc.getIssueRevision());
        String factRevision = String.valueOf(doc.getFactRevision() == null ? 0L : doc.getFactRevision());
        if (doc.getOrganize() == null
                || !factRevision.equals(doc.getOrganize().getLedgerFactRevision())) {
            return stale("organize.ledgerFactRevision != factRevision=" + factRevision);
        }
        Set<String> issueIds = ids(doc.getAnalysisIssues(), AnalysisIssue::getIssueId);
        Set<String> elementIds = ids(doc.getOrganize().getElements(), AnalysisElement::getElementId);
        Set<String> propositionIds = ids(doc.getOrganize().getPropositions(), AnalysisProposition::getPropositionId);
        if (issueIds.isEmpty() || elementIds.isEmpty() || propositionIds.isEmpty()) {
            return stale("canonical issue/element/proposition ledger missing");
        }
        Set<String> verifiedAuthorityIds = new LinkedHashSet<>();
        if (doc.getAuthorityRefs() != null) {
            for (AuthorityRef ref : doc.getAuthorityRefs()) {
                if (ref == null) continue;
                if (ref.getValidationStatus() == AuthorityRef.ValidationStatus.VERIFIED
                        && !StringUtils.hasText(ref.getRetrievalHitId())) {
                    return stale("verified AuthorityRef missing retrievalHitId");
                }
                if (ref.getValidationStatus() == AuthorityRef.ValidationStatus.VERIFIED
                        && !current(ref.getSessionId(), ref.getRevision(), doc.getSessionId(), issueRevision)) {
                    return stale("verified AuthorityRef stale: " + ref.getRetrievalHitId());
                }
                if (ref.getValidationStatus() == AuthorityRef.ValidationStatus.VERIFIED) {
                    verifiedAuthorityIds.add(ref.getRetrievalHitId());
                }
            }
        }
        for (AnalysisIssue issue : doc.getAnalysisIssues()) {
            if (issue == null
                    || !current(issue.getSessionId(), issue.getRevision(), doc.getSessionId(), issueRevision)) {
                return stale("AnalysisIssue stale: " + (issue == null ? "null" : issue.getIssueId()));
            }
        }
        for (IssueConclusion conclusion : doc.getIssueConclusions()) {
            if (conclusion == null
                    || !current(conclusion.getSessionId(), conclusion.getRevision(), doc.getSessionId(), issueRevision)
                    || !issueIds.contains(conclusion.getIssueId())
                    || !elementIds.containsAll(safe(conclusion.getSupportingElementIds()))
                    || !elementIds.containsAll(safe(conclusion.getAdverseElementIds()))
                    || !elementIds.containsAll(safe(conclusion.getUnknownElementIds()))) {
                return stale("IssueConclusion stale or unresolved: "
                        + (conclusion == null ? "null" : conclusion.getIssueId()));
            }
            Set<String> missingAuthorities = new LinkedHashSet<>();
            safe(conclusion.getAuthorityRefs()).stream()
                    .filter(id -> !verifiedAuthorityIds.contains(id)).forEach(missingAuthorities::add);
            safe(conclusion.getCounterAuthorityRefs()).stream()
                    .filter(id -> !verifiedAuthorityIds.contains(id)).forEach(missingAuthorities::add);
            if (!missingAuthorities.isEmpty()) {
                return stale("IssueConclusion authorityRefs unresolved/non-current: " + missingAuthorities);
            }
        }
        for (AnalysisElement element : doc.getOrganize().getElements()) {
            if (element == null || !doc.getSessionId().equals(element.getSessionId())
                    || !factRevision.equals(element.getRevision())
                    || !propositionIds.containsAll(safe(element.getPropositionIds()))) {
                return stale("element stale for factRevision: "
                        + (element == null ? "null" : element.getElementId()));
            }
        }
        for (AnalysisProposition proposition : doc.getOrganize().getPropositions()) {
            if (proposition == null || !doc.getSessionId().equals(proposition.getSessionId())
                    || !factRevision.equals(proposition.getRevision())) {
                return stale("proposition stale for factRevision: "
                        + (proposition == null ? "null" : proposition.getPropositionId()));
            }
        }
        if (!requireEvidenceSnapshot) {
            return new Validation(Readiness.READY, "");
        }
        if (doc.getEvidenceSnapshot() == null) {
            return stale("EvidenceSnapshot missing");
        }
        if (!doc.getSessionId().equals(doc.getEvidenceSnapshot().getSessionId())) {
            return stale("EvidenceSnapshot.sessionId mismatch");
        }
        if (!factRevision.equals(doc.getEvidenceSnapshot().getSourceRevision())) {
            return stale("EvidenceSnapshot.sourceRevision != factRevision=" + factRevision);
        }
        if (!StringUtils.hasText(doc.getEvidenceSnapshot().getHash())) {
            return stale("EvidenceSnapshot.hash missing");
        }
        Set<String> resolvableEvidence = resolvableEvidenceIds(doc);
        Set<String> missingEvidence = new LinkedHashSet<>();
        for (AnalysisProposition proposition : doc.getOrganize().getPropositions()) {
            List<String> positive = proposition.getEvidenceIds() != null && !proposition.getEvidenceIds().isEmpty()
                    ? proposition.getEvidenceIds() : proposition.getSupportingFactIds();
            safe(positive).stream().filter(id -> !resolvableEvidence.contains(id)).forEach(missingEvidence::add);
            safe(proposition.getAdverseFactIds()).stream()
                    .filter(id -> !resolvableEvidence.contains(id)).forEach(missingEvidence::add);
        }
        if (!missingEvidence.isEmpty()) {
            return stale("unresolved evidence IDs=" + missingEvidence);
        }
        return new Validation(Readiness.READY, "");
    }

    private static Validation stale(String message) {
        return new Validation(Readiness.STALE_RESULT, message);
    }

    private static Set<String> resolvableEvidenceIds(CaseAnalysisSessionDocument doc) {
        Set<String> ids = new LinkedHashSet<>();
        if (doc.getEvidenceSnapshot() != null && doc.getEvidenceSnapshot().getEvidence() != null) {
            for (EvidenceRef ref : doc.getEvidenceSnapshot().getEvidence()) {
                if (ref == null) continue;
                add(ids, ref.getEvidenceId(), ref.getFactId(), ref.getAttachmentId(), ref.getRetrievalHitId());
            }
        }
        if (doc.getOrganize() != null) {
            for (AnalysisProposition proposition : safe(doc.getOrganize().getPropositions())) {
                if (proposition == null) {
                    continue;
                }
                addRefs(ids, proposition.getSourceRefs());
            }
            for (AnalysisElement row : safe(doc.getOrganize().getElements())) {
                addRefs(ids, row == null ? null : row.getSourceRefs());
            }
            for (var fact : safe(doc.getOrganize().getCaseFacts())) {
                if (fact == null) {
                    continue;
                }
                add(ids, fact.getCaseFactId(), fact.getFactId());
                safe(fact.getEvidenceIds()).forEach(id -> add(ids, id));
            }
        }
        return ids;
    }

    private static void addRefs(Set<String> ids, List<SourceRef> refs) {
        for (SourceRef ref : safe(refs)) {
            if (ref != null) add(ids, ref.refId(), ref.factId(), ref.attachmentId());
        }
    }

    private static void add(Set<String> ids, String... values) {
        for (String value : values) if (StringUtils.hasText(value)) ids.add(value);
    }

    private static <T> List<T> safe(List<T> values) {
        return values == null ? List.of() : values;
    }

    private static boolean current(String rowSession, String rowRevision, String session, String revision) {
        return session.equals(rowSession) && revision.equals(rowRevision);
    }

    private static <T> Set<String> ids(List<T> rows, java.util.function.Function<T, String> getter) {
        Set<String> out = new LinkedHashSet<>();
        if (rows != null) {
            for (T row : rows) {
                if (row != null && StringUtils.hasText(getter.apply(row))) out.add(getter.apply(row));
            }
        }
        return out;
    }

    static List<SourceRef> safeRefs(List<SourceRef> refs) {
        if (refs == null) return List.of();
        List<SourceRef> out = new ArrayList<>();
        for (SourceRef ref : refs) {
            if (ref == null) continue;
            out.add(new SourceRef(
                    ref.attachmentId(), ref.fileName(), ref.pageFrom(), ref.pageTo(), ref.factId(),
                    null, ref.confidence(), ref.type(), ref.refId()));
        }
        return List.copyOf(out);
    }

    private static AnalysisIssue copy(AnalysisIssue source) {
        AnalysisIssue target = new AnalysisIssue();
        target.setIssueId(source.getIssueId());
        target.setTitle(source.getTitle());
        target.setDomain(source.getDomain());
        target.setScenarioCode(source.getScenarioCode());
        target.setElementCodes(copyList(source.getElementCodes()));
        target.setRole(source.getRole());
        target.setDecisionImpact(source.getDecisionImpact());
        target.setElementIds(copyList(source.getElementIds()));
        target.setDependsOnIssueIds(copyList(source.getDependsOnIssueIds()));
        target.setFactIds(copyList(source.getFactIds()));
        target.setStatus(source.getStatus());
        target.setSessionId(source.getSessionId());
        target.setRevision(source.getRevision());
        target.setCreatedAt(source.getCreatedAt());
        target.setSourceRefs(safeRefs(source.getSourceRefs()));
        return target;
    }

    private static IssueConclusion copy(IssueConclusion source) {
        IssueConclusion target = new IssueConclusion();
        target.setIssueId(source.getIssueId());
        target.setSupportingElementIds(copyList(source.getSupportingElementIds()));
        target.setAdverseElementIds(copyList(source.getAdverseElementIds()));
        target.setUnknownElementIds(copyList(source.getUnknownElementIds()));
        target.setAuthorityRefs(copyList(source.getAuthorityRefs()));
        target.setCounterAuthorityRefs(copyList(source.getCounterAuthorityRefs()));
        target.setPartyArguments(source.getPartyArguments() == null
                ? java.util.Map.of() : new java.util.LinkedHashMap<>(source.getPartyArguments()));
        target.setEstablishedFactIds(copyList(source.getEstablishedFactIds()));
        target.setUnprovenElementIds(copyList(source.getUnprovenElementIds()));
        target.setEvidenceGapIds(copyList(source.getEvidenceGapIds()));
        target.setNextActions(copyList(source.getNextActions()));
        target.setConclusionType(source.getConclusionType());
        target.setConclusion(source.getConclusion());
        target.setConditions(copyList(source.getConditions()));
        target.setSessionId(source.getSessionId());
        target.setRevision(source.getRevision());
        target.setCreatedAt(source.getCreatedAt());
        target.setSourceRefs(safeRefs(source.getSourceRefs()));
        return target;
    }

    private static AuthorityRef copy(AuthorityRef source) {
        AuthorityRef target = new AuthorityRef();
        target.setRetrievalHitId(source.getRetrievalHitId());
        target.setRqId(source.getRqId());
        target.setIssueIds(copyList(source.getIssueIds()));
        target.setAuthorityType(source.getAuthorityType());
        target.setTitle(source.getTitle());
        target.setArticleOrCaseNo(source.getArticleOrCaseNo());
        target.setEffectiveStatus(source.getEffectiveStatus());
        target.setTextAnchor(null);
        target.setValidationStatus(source.getValidationStatus());
        target.setSessionId(source.getSessionId());
        target.setRevision(source.getRevision());
        target.setCreatedAt(source.getCreatedAt());
        target.setSourceRefs(safeRefs(source.getSourceRefs()));
        return target;
    }

    private static AnalysisProposition copy(AnalysisProposition source) {
        AnalysisProposition target = new AnalysisProposition();
        target.setPropositionId(source.getPropositionId());
        target.setText(source.getText());
        target.setStatus(source.getStatus());
        target.setInformationState(source.getInformationState());
        target.setSupportingFactIds(copyList(source.getSupportingFactIds()));
        target.setAdverseFactIds(copyList(source.getAdverseFactIds()));
        target.setEvidenceIds(copyList(source.getEvidenceIds()));
        target.setBurdenParty(source.getBurdenParty());
        target.setBurdenType(source.getBurdenType());
        target.setCurrentProofStrength(source.getCurrentProofStrength());
        target.setSessionId(source.getSessionId());
        target.setRevision(source.getRevision());
        target.setCreatedAt(source.getCreatedAt());
        target.setSourceRefs(safeRefs(source.getSourceRefs()));
        return target;
    }

    private static AnalysisElement copy(AnalysisElement source) {
        AnalysisElement target = new AnalysisElement();
        target.setElementId(source.getElementId());
        target.setDomain(source.getDomain());
        target.setScenarioCode(source.getScenarioCode());
        target.setElementCode(source.getElementCode());
        target.setName(source.getName());
        target.setImportance(source.getImportance());
        target.setPropositionIds(copyList(source.getPropositionIds()));
        target.setSupportingFactIds(copyList(source.getSupportingFactIds()));
        target.setAdverseFactIds(copyList(source.getAdverseFactIds()));
        target.setContestedFactIds(copyList(source.getContestedFactIds()));
        target.setEvidenceIds(copyList(source.getEvidenceIds()));
        target.setSupportStatus(source.getSupportStatus());
        target.setInformationState(source.getInformationState());
        target.setMissingFactQuestions(copyList(source.getMissingFactQuestions()));
        target.setBurdenParty(source.getBurdenParty());
        target.setBurdenType(source.getBurdenType());
        target.setCurrentProofStrength(source.getCurrentProofStrength());
        target.setSessionId(source.getSessionId());
        target.setRevision(source.getRevision());
        target.setCreatedAt(source.getCreatedAt());
        target.setSourceRefs(safeRefs(source.getSourceRefs()));
        return target;
    }

    private static EvidenceRef copy(EvidenceRef source) {
        EvidenceRef target = new EvidenceRef();
        target.setEvidenceId(source.getEvidenceId());
        target.setType(source.getType());
        target.setOrigin(source.getOrigin());
        target.setLocator(source.getLocator());
        target.setDisplayName(source.getDisplayName());
        target.setStatus(source.getStatus());
        target.setUsableFor(copyList(source.getUsableFor()));
        target.setProhibitedFor(copyList(source.getProhibitedFor()));
        target.setResolutionState(source.getResolutionState());
        target.setAuthorityLevel(source.getAuthorityLevel());
        target.setIssueId(source.getIssueId());
        target.setSourceVersion(source.getSourceVersion());
        target.setAttachmentId(source.getAttachmentId());
        target.setFactId(source.getFactId());
        target.setRetrievalHitId(source.getRetrievalHitId());
        return target;
    }

    private static <T> List<T> copyList(List<T> values) {
        return values == null ? new ArrayList<>() : new ArrayList<>(values);
    }
}
