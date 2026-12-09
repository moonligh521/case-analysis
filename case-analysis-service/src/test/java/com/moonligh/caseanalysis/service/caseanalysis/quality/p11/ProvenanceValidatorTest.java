package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProvenanceValidatorTest {
    private final ProvenanceValidator validator = new ProvenanceValidator();

    @Test
    void cleanProvenancePasses() {
        var issues = validator.validate(P11ValidationContext.from(P11TestFixtures.clean("CONTRACT")));
        assertTrue(issues.stream().noneMatch(i -> i.severity() == P11IssueSeverity.BLOCKER), issues.toString());
    }

    @Test
    void missingSourcesUnverifiedAuthorityAndNewResultIdBlock() {
        var doc = P11TestFixtures.clean("CONTRACT");
        String authorityId = doc.getAuthorityRefs().get(0).getRetrievalHitId();
        String assertedElement = doc.getIssueConclusions().get(0).getSupportingElementIds().get(0);
        P11ValidationSupport.element(P11ValidationContext.from(doc), assertedElement).setSourceRefs(List.of());
        AuthorityRef authority = doc.getAuthorityRefs().get(0);
        authority.setValidationStatus(AuthorityRef.ValidationStatus.UNRESOLVED);
        authority.setTextAnchor("");
        var sourceIds = new java.util.ArrayList<>(doc.getResults().getOpinion().getSourceIds());
        sourceIds.add("model-invented-source");
        doc.getResults().getOpinion().setSourceIds(sourceIds);

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertEquals("STEP2/P03", issue(issues, "P11_SOURCE_REF_MISSING").repairStep());
        assertEquals(List.of(authorityId), issue(issues, "P11_AUTHORITY_NOT_VERIFIED").relatedIds());
        assertEquals(List.of(authorityId), issue(issues, "P11_AUTHORITY_ANCHOR_MISSING").relatedIds());
        assertEquals("STEP4/P08", issue(issues, "P11_NEW_RESULT_SOURCE_ID").repairStep());
    }

    @Test
    void unresolvedEvidenceIdBlocksAtMaterialStage() {
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.getOrganize().getPropositions().get(0).setEvidenceIds(List.of("missing-evidence"));

        P11QualityIssue issue = issue(
                validator.validate(P11ValidationContext.from(doc)), "P11_EVIDENCE_UNRESOLVED");

        assertEquals(P11IssueSeverity.BLOCKER, issue.severity());
        assertEquals(List.of("missing-evidence"), issue.relatedIds());
        assertEquals("STEP2/P03", issue.repairStep());
    }

    @Test
    void assertedResultStatementRequiresItsOwnProvenance() {
        var doc = P11TestFixtures.clean("CONTRACT");
        var statement = doc.getResults().getOpinion().getSections().get(0);
        statement.remove("sourceIds");
        statement.remove("sourceRefs");

        P11QualityIssue issue = issue(
                validator.validate(P11ValidationContext.from(doc)), "P11_RESULT_STATEMENT_SOURCE_MISSING");

        assertEquals(List.of("opinion", "issue-1"), issue.relatedIds());
        assertEquals("STEP4/P08", issue.repairStep());
    }

    @Test
    void legacyFactLedgerEvidenceIdsAreNotRequired() {
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.getFactLedger().forEach(f -> f.setEvidenceIds(List.of()));

        assertTrue(validator.validate(P11ValidationContext.from(doc)).stream()
                .noneMatch(i -> "P11_SOURCE_REF_MISSING".equals(i.code())));
    }

    @Test
    void unsupportedPropositionSupportBlocksCertainConclusion() {
        var doc = P11TestFixtures.clean("CONTRACT");
        AuthorityRef authority = doc.getAuthorityRefs().get(0);
        authority.setPropositionSupport(AuthorityRef.PropositionSupport.UNSUPPORTED);

        P11QualityIssue issue = issue(
                validator.validate(P11ValidationContext.from(doc)),
                "P11_AUTHORITY_DOES_NOT_SUPPORT");

        assertEquals(P11IssueSeverity.BLOCKER, issue.severity());
        assertEquals(List.of(authority.getRetrievalHitId()), issue.relatedIds());
    }

    @Test
    void unreferencedUnresolvedAuthorityDoesNotBlock() {
        var doc = P11TestFixtures.clean("CONTRACT");
        AuthorityRef unused = new AuthorityRef();
        unused.setRetrievalHitId("unused");
        unused.setValidationStatus(AuthorityRef.ValidationStatus.UNRESOLVED);
        doc.getAuthorityRefs().add(unused);

        assertTrue(validator.validate(P11ValidationContext.from(doc)).stream()
                .noneMatch(i -> i.relatedIds().contains("unused")));
    }

    @Test
    void conclusionAuthorityMustResolveThroughCurrentIssueResearchQuestion() {
        var doc = P11TestFixtures.clean("CONTRACT");
        AuthorityRef authority = doc.getAuthorityRefs().get(0);
        doc.getAuthorityRefs().stream()
                .filter(row -> authority.getRetrievalHitId().equals(row.getRetrievalHitId()))
                .forEach(row -> row.setIssueIds(List.of()));

        P11QualityIssue issue = issue(
                validator.validate(P11ValidationContext.from(doc)),
                "P11_AUTHORITY_TOPOLOGY_INVALID");

        assertEquals(P11IssueSeverity.BLOCKER, issue.severity());
        assertEquals(List.of(authority.getRetrievalHitId()), issue.relatedIds());
    }

    @Test
    void retrievalHitSourceDoesNotRequireAttachmentPages() {
        var doc = P11TestFixtures.clean("CONTRACT");
        AuthorityRef authority = doc.getAuthorityRefs().get(0);
        authority.setSourceRefs(List.of(new SourceRef(
                null, null, null, null, null, authority.getTextAnchor(), null,
                SourceRefType.RETRIEVAL_HIT, authority.getRetrievalHitId())));

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertTrue(issues.stream().noneMatch(i -> i.relatedIds().contains(authority.getRetrievalHitId())));
    }

    @Test
    void ruleOnlyUnknownElementWarnsInsteadOfBlockingForMissingPages() {
        var doc = P11TestFixtures.clean("CONTRACT");
        var element = doc.getOrganize().getElements().get(0);
        element.setSupportStatus(SupportStatus.UNKNOWN);
        element.setSourceRefs(List.of(new SourceRef(
                null, null, null, null, null, "生产规则", null,
                SourceRefType.RULE, "CONTRACT_CORE:1.1.0:PERFORMANCE")));
        doc.getIssueConclusions().get(0).setConclusionType(
                com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion.ConclusionType.CONDITIONAL);

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertTrue(issues.stream().noneMatch(i -> i.severity() == P11IssueSeverity.BLOCKER
                && i.relatedIds().contains(element.getElementId())));
        assertEquals(P11IssueSeverity.WARNING,
                issue(issues, "P11_UNPROVEN_ELEMENT").severity());
    }

    @Test
    void establishedUserStatementNeedsQuoteAndRefIdButNoPages() {
        var doc = P11TestFixtures.clean("CONTRACT");
        var fact = doc.getOrganize().getCaseFacts().get(0);
        fact.setSourceRefs(List.of(new SourceRef(
                null, null, null, null, "statement-1", "用户明确陈述已履行", null,
                SourceRefType.USER_STATEMENT, "statement-1")));

        assertTrue(validator.validate(P11ValidationContext.from(doc)).stream()
                .noneMatch(i -> i.relatedIds().contains(fact.getCaseFactId())));
    }

    private static P11QualityIssue issue(List<P11QualityIssue> issues, String code) {
        return issues.stream().filter(i -> code.equals(i.code())).findFirst().orElseThrow();
    }
}
