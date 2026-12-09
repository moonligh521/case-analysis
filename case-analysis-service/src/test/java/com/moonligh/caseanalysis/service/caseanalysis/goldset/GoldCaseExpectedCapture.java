package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.service.caseanalysis.quality.p11.P11IssueSeverity;
import com.moonligh.caseanalysis.service.p01p02.MaterialFieldCandidate;
import com.moonligh.caseanalysis.service.p01p02.P01MaterialExtractionService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Maps a production Gold actual snapshot into the Expected annotation contract. */
final class GoldCaseExpectedCapture {
    private static final Set<String> P02_FIELD_TYPES = Set.of(
            "AMOUNT", "PARTY_NAME", "DATE", "CONTRACT_NO", "PAYMENT_FLOW", "INVOICE");
    private static final Pattern CODE = Pattern.compile("^[A-Z][A-Z0-9_]{0,63}$");
    private static final Pattern ID = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._:-]{0,127}$");

    private GoldCaseExpectedCapture() {}

    static CaseAnalysisGoldCase.Expected fromActual(
            GoldCaseActualSnapshot actual, List<String> forbiddenIssueElementCodes) {
        List<CaseFact> usableFacts = actual.facts().stream()
                .filter(GoldCaseExpectedCapture::hasUsableSourceRefs)
                .filter(fact -> fact.getPredicate() != null && CODE.matcher(fact.getPredicate()).matches())
                .toList();
        Set<String> factIds = usableFacts.stream()
                .map(CaseFact::getCaseFactId)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        Map<String, CaseAnalysisGoldCase.ExpectedAnchor> anchors = new LinkedHashMap<>();
        for (P01MaterialExtractionService.Anchor anchor : actual.p01Anchors()) {
            if (usableAnchor(anchor.anchorId(), anchor.materialId(), anchor.fileName(), anchor.quote())) {
                anchors.putIfAbsent(anchor.anchorId(), new CaseAnalysisGoldCase.ExpectedAnchor(
                        anchor.anchorId(),
                        anchor.materialId(),
                        anchor.fileName(),
                        anchor.pageNo() == null ? 1 : anchor.pageNo(),
                        anchor.quote()));
            }
        }
        for (CaseFact fact : usableFacts) {
            for (SourceRef ref : safe(fact.getSourceRefs())) {
                if (!usableAnchor(ref.refId(), ref.attachmentId(), ref.fileName(), ref.quote())) continue;
                anchors.put(ref.refId(), new CaseAnalysisGoldCase.ExpectedAnchor(
                        ref.refId(),
                        ref.attachmentId(),
                        ref.fileName(),
                        ref.pageFrom() == null ? 1 : ref.pageFrom(),
                        ref.quote()));
            }
        }

        List<CaseAnalysisGoldCase.P02Field> p02Fields = new ArrayList<>();
        int p02Index = 1;
        Set<String> seenP02 = new LinkedHashSet<>();
        for (MaterialFieldCandidate candidate : actual.p02Candidates()) {
            String type = candidate.getFieldTypeCode();
            if (type == null || type.isBlank()) continue;
            if (!P02_FIELD_TYPES.contains(type)) continue;
            if (candidate.getNormalizedValue() == null || candidate.getNormalizedValue().isBlank()) continue;
            if (candidate.getFileName() == null || candidate.getFileName().isBlank()) continue;
            String key = type + "|" + candidate.getNormalizedValue() + "|" + candidate.getPageNo()
                    + "|" + candidate.getFileName();
            if (!seenP02.add(key)) continue;
            String id = "PF-" + type + "-" + (p02Index++);
            p02Fields.add(new CaseAnalysisGoldCase.P02Field(
                    id,
                    type,
                    candidate.getNormalizedValue(),
                    candidate.getPageNo(),
                    candidate.getFileName(),
                    true,
                    true));
        }

        List<CaseAnalysisGoldCase.ExpectedFact> facts = usableFacts.stream()
                .map(fact -> new CaseAnalysisGoldCase.ExpectedFact(
                        fact.getCaseFactId(),
                        fact.getSessionId(),
                        fact.getSubject(),
                        fact.getPredicate(),
                        fact.getObject(),
                        fact.getTime(),
                        fact.getAmount(),
                        fact.getUnit(),
                        fact.getStatus(),
                        fact.getRevision(),
                        String.valueOf(fact.getInformationState()),
                        safe(fact.getSourceRefs()).stream().map(SourceRef::refId).toList(),
                        null))
                .toList();

        List<CaseAnalysisGoldCase.ExpectedProposition> propositions = actual.propositions().stream()
                .filter(row -> factIds.containsAll(safe(row.getSupportingFactIds()))
                        && factIds.containsAll(safe(row.getAdverseFactIds())))
                .map(row -> new CaseAnalysisGoldCase.ExpectedProposition(
                        row.getPropositionId(),
                        String.valueOf(row.getStatus()),
                        copy(row.getSupportingFactIds()),
                        copy(row.getAdverseFactIds()),
                        copy(row.getEvidenceIds())))
                .toList();
        Set<String> propositionIds = propositions.stream()
                .map(CaseAnalysisGoldCase.ExpectedProposition::id)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        List<CaseAnalysisGoldCase.ExpectedElement> elements = actual.elements().stream()
                .filter(row -> factIds.containsAll(safe(row.getSupportingFactIds()))
                        && factIds.containsAll(safe(row.getAdverseFactIds()))
                        && factIds.containsAll(safe(row.getContestedFactIds()))
                        && propositionIds.containsAll(safe(row.getPropositionIds())))
                .map(row -> new CaseAnalysisGoldCase.ExpectedElement(
                        row.getElementId(),
                        row.getElementCode(),
                        String.valueOf(row.getSupportStatus()),
                        copy(row.getPropositionIds()),
                        copy(row.getSupportingFactIds()),
                        copy(row.getAdverseFactIds()),
                        copy(row.getContestedFactIds()),
                        copy(row.getEvidenceIds())))
                .toList();
        Set<String> elementIds = elements.stream()
                .map(CaseAnalysisGoldCase.ExpectedElement::id)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        List<CaseAnalysisGoldCase.ExpectedIssue> issues = actual.issues().stream()
                .filter(row -> row.getStatus() == AnalysisIssue.Status.ACTIVE)
                .filter(row -> elementIds.containsAll(safe(row.getElementIds())))
                .map(row -> new CaseAnalysisGoldCase.ExpectedIssue(
                        row.getIssueId(),
                        copy(row.getElementIds()),
                        copy(row.getElementCodes()),
                        String.valueOf(row.getStatus()),
                        true))
                .toList();
        Set<String> issueIds = issues.stream()
                .map(CaseAnalysisGoldCase.ExpectedIssue::id)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        List<CaseAnalysisGoldCase.ExpectedResearchQuestion> researchQuestions =
                actual.researchQuestions().stream()
                        .filter(row -> issueIds.containsAll(safe(row.getIssueIds())))
                        .map(row -> new CaseAnalysisGoldCase.ExpectedResearchQuestion(
                                row.getRqId(),
                                copy(row.getIssueIds()),
                                String.valueOf(row.getType()),
                                String.valueOf(row.getCoverageStatus())))
                        .toList();
        Set<String> rqIds = researchQuestions.stream()
                .map(CaseAnalysisGoldCase.ExpectedResearchQuestion::id)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        List<CaseAnalysisGoldCase.ExpectedAuthority> authorities = actual.authorities().stream()
                .filter(row -> rqIds.contains(row.getRqId())
                        && issueIds.containsAll(safe(row.getIssueIds())))
                .map(row -> new CaseAnalysisGoldCase.ExpectedAuthority(
                        row.getRetrievalHitId() + ":" + row.getRqId(),
                        List.of(row.getRqId()),
                        copy(row.getIssueIds()),
                        String.valueOf(row.getAuthorityType()),
                        String.valueOf(row.getValidationStatus()),
                        row.getTextAnchor()))
                .toList();

        List<CaseAnalysisGoldCase.ExpectedGap> gaps = actual.evidenceGaps().stream()
                .filter(row -> propositionIds.contains(row.getPropositionId()))
                .filter(row -> elementIds.containsAll(safe(row.getElementIds())))
                .filter(row -> row.getGap() != null && !row.getGap().isBlank())
                .filter(row -> row.getAction() != null && !row.getAction().isBlank())
                .filter(row -> row.getPriority() != null && !row.getPriority().isBlank())
                .map(row -> new CaseAnalysisGoldCase.ExpectedGap(
                        row.getRowId(),
                        row.getPropositionId(),
                        copy(row.getElementIds()),
                        row.getGap(),
                        row.getAction(),
                        row.getPriority()))
                .toList();
        Set<String> gapIds = gaps.stream()
                .map(CaseAnalysisGoldCase.ExpectedGap::id)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        List<CaseAnalysisGoldCase.ExpectedConclusion> conclusions = actual.issueConclusions().stream()
                .filter(row -> issueIds.contains(row.getIssueId()))
                .filter(row -> row.getAuthorityRefs() != null && !row.getAuthorityRefs().isEmpty())
                .filter(row -> elementIds.containsAll(safe(row.getSupportingElementIds()))
                        && elementIds.containsAll(safe(row.getAdverseElementIds())))
                .filter(row -> safe(row.getEvidenceGapIds()).stream()
                        .allMatch(id -> gapIds.contains(id) || elementIds.contains(id)))
                .map(row -> new CaseAnalysisGoldCase.ExpectedConclusion(
                        row.getConclusionId(),
                        row.getIssueId(),
                        copy(row.getSupportingElementIds()),
                        copy(row.getAdverseElementIds()),
                        copy(row.getAuthorityRefs()),
                        copy(row.getCounterAuthorityRefs()),
                        copy(row.getEvidenceGapIds()),
                        copy(row.getConditions()),
                        String.valueOf(row.getConclusionType())))
                .toList();

        List<String> blockers = actual.p11Findings().stream()
                .filter(row -> row.severity() == P11IssueSeverity.BLOCKER)
                .map(row -> row.code())
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        if (anchors.isEmpty() || p02Fields.isEmpty() || facts.isEmpty() || propositions.isEmpty()
                || elements.isEmpty() || issues.isEmpty() || researchQuestions.isEmpty()
                || authorities.isEmpty() || conclusions.isEmpty() || gaps.isEmpty()
                || blockers.isEmpty()) {
            throw new IllegalStateException("Captured expected is missing required non-empty dimensions:"
                    + " anchors=" + anchors.size()
                    + " p02=" + p02Fields.size()
                    + " facts=" + facts.size()
                    + " props=" + propositions.size()
                    + " elements=" + elements.size()
                    + " issues=" + issues.size()
                    + " rqs=" + researchQuestions.size()
                    + " authorities=" + authorities.size()
                    + " conclusions=" + conclusions.size()
                    + " gaps=" + gaps.size()
                    + " blockers=" + blockers.size());
        }

        return new CaseAnalysisGoldCase.Expected(
                "NOT_EVALUATED",
                List.copyOf(anchors.values()),
                p02Fields,
                facts,
                propositions,
                elements,
                issues,
                List.copyOf(forbiddenIssueElementCodes),
                researchQuestions,
                authorities,
                conclusions,
                gaps,
                blockers);
    }

    static CaseAnalysisGoldCase capture(
            CaseAnalysisGoldCase skeleton, List<String> forbiddenIssueElementCodes) {
        GoldCaseActualSnapshot actual =
                new DeterministicGoldCaseExecutionAdapter().execute(skeleton.executionInput());
        return new CaseAnalysisGoldCase(
                skeleton.schemaVersion(),
                skeleton.caseId(),
                skeleton.domain(),
                skeleton.scenarioCodes(),
                skeleton.input(),
                skeleton.executionFixture(),
                fromActual(actual, forbiddenIssueElementCodes));
    }

    private static boolean hasUsableSourceRefs(CaseFact fact) {
        List<SourceRef> refs = safe(fact.getSourceRefs());
        if (refs.isEmpty()) return false;
        return refs.stream().allMatch(ref ->
                usableAnchor(ref.refId(), ref.attachmentId(), ref.fileName(), ref.quote()));
    }

    private static boolean usableAnchor(String id, String materialId, String fileName, String quote) {
        return id != null && ID.matcher(id).matches()
                && materialId != null && ID.matcher(materialId).matches()
                && fileName != null && !fileName.isBlank()
                && quote != null && !quote.isBlank();
    }

    private static List<String> copy(List<String> values) {
        return values == null ? List.of() : List.copyOf(values);
    }

    private static <T> List<T> safe(List<T> values) {
        return values == null ? List.of() : values;
    }
}
