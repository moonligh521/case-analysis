package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** Gold annotation contract: frozen inputs plus expected outcomes, never actual execution output. */
@JsonIgnoreProperties(ignoreUnknown = false)
public record CaseAnalysisGoldCase(
        String schemaVersion,
        String caseId,
        String domain,
        List<String> scenarioCodes,
        Input input,
        ExecutionFixture executionFixture,
        Expected expected) {

    public GoldCaseInput executionInput() {
        return new GoldCaseInput(caseId, domain, scenarioCodes, input, executionFixture);
    }

    @JsonIgnoreProperties(ignoreUnknown = false)
    public record Input(
            String summary,
            String analysisFocus,
            String ourRole,
            String goal,
            List<ConfirmedMaterial> confirmedOcr) {}

    @JsonIgnoreProperties(ignoreUnknown = false)
    public record ConfirmedMaterial(String materialId, String fileName, List<Page> pages) {}

    @JsonIgnoreProperties(ignoreUnknown = false)
    public record Page(int pageNo, String text, String status) {}

    @JsonIgnoreProperties(ignoreUnknown = false)
    public record ExpectedAnchor(
            String anchorId, String materialId, String fileName, int pageNo, String quote) {}

    @JsonIgnoreProperties(ignoreUnknown = false)
    public record ExecutionFixture(List<AuthorityHit> authorityHits, List<String> p11Mutations) {}

    @JsonIgnoreProperties(ignoreUnknown = false)
    public record AuthorityHit(
            String retrievalHitId,
            String authorityType,
            String title,
            String articleOrCaseNo,
            String effectiveStatus,
            String textAnchor) {}

    @JsonIgnoreProperties(ignoreUnknown = false)
    public record Expected(
            String p01Status,
            List<ExpectedAnchor> sourceAnchors,
            List<P02Field> p02Fields,
            List<ExpectedFact> facts,
            List<ExpectedProposition> propositions,
            List<ExpectedElement> elements,
            List<ExpectedIssue> issues,
            List<String> forbiddenIssueElementCodes,
            List<ExpectedResearchQuestion> researchQuestions,
            List<ExpectedAuthority> authorities,
            List<ExpectedConclusion> issueConclusions,
            List<ExpectedGap> evidenceGaps,
            List<String> p11Blockers) {}

    @JsonIgnoreProperties(ignoreUnknown = false)
    public record P02Field(
            String id,
            String fieldType,
            String normalizedValue,
            Integer pageNo,
            String fileName,
            boolean mustLocate,
            boolean presentInMaterial) {}

    @JsonIgnoreProperties(ignoreUnknown = false)
    public record ExpectedFact(
            String id,
            String sessionId,
            String subject,
            String predicate,
            String object,
            String time,
            java.math.BigDecimal amount,
            String unit,
            String status,
            String revision,
            String state,
            List<String> anchorIds,
            @JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> derivedFromFactIds) {}

    @JsonIgnoreProperties(ignoreUnknown = false)
    public record ExpectedProposition(
            String id,
            String state,
            List<String> supportingFactIds,
            List<String> adverseFactIds,
            List<String> evidenceIds) {}

    @JsonIgnoreProperties(ignoreUnknown = false)
    public record ExpectedElement(
            String id,
            String code,
            String state,
            List<String> propositionIds,
            List<String> supportingFactIds,
            List<String> adverseFactIds,
            List<String> contestedFactIds,
            List<String> evidenceIds) {}

    @JsonIgnoreProperties(ignoreUnknown = false)
    public record ExpectedIssue(
            String id, List<String> elementIds, List<String> elementCodes, String status, boolean required) {}

    @JsonIgnoreProperties(ignoreUnknown = false)
    public record ExpectedResearchQuestion(
            String id, List<String> issueIds, String type, String coverageStatus) {}

    @JsonIgnoreProperties(ignoreUnknown = false)
    public record ExpectedAuthority(
            String id, List<String> rqIds, List<String> issueIds,
            String type, String status, String textAnchor) {}

    @JsonIgnoreProperties(ignoreUnknown = false)
    public record ExpectedConclusion(
            String id,
            String issueId,
            List<String> supportingElementIds,
            List<String> adverseElementIds,
            List<String> authorityRefs,
            List<String> counterAuthorityRefs,
            List<String> evidenceGapIds,
            List<String> conditions,
            String type) {}

    @JsonIgnoreProperties(ignoreUnknown = false)
    public record ExpectedGap(
            String id,
            String propositionId,
            List<String> elementIds,
            String gap,
            String action,
            String priority) {}

}
