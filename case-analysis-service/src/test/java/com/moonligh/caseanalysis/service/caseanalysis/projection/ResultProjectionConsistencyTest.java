package com.moonligh.caseanalysis.service.caseanalysis.projection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.service.caseanalysis.context.CaseContextCompiler;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ResultProjectionConsistencyTest {

    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    @Test
    void contextAndAllTabsUseOnlyCurrentConclusionProjection() throws Exception {
        var doc = EvidenceMatrixProjectorTest.document();
        AuthorityRef verified = authority("law-verified", AuthorityRef.ValidationStatus.VERIFIED);
        AuthorityRef unresolved = authority("law-unresolved", AuthorityRef.ValidationStatus.UNRESOLVED);
        doc.setAuthorityRefs(List.of(verified, unresolved));
        doc.getIssueConclusions().get(0).setAuthorityRefs(List.of("law-verified"));

        var projectionContext = IssueConclusionProjectionContext.from(doc);
        String contextJson = mapper.writeValueAsString(projectionContext);
        assertFalse(contextJson.contains("RAW_ORGANIZE_FULL_TEXT"));
        assertFalse(contextJson.contains("原始材料全文不得进入结果上下文"));

        CaseAnalysisContext pipeline = new CaseAnalysisContext();
        pipeline.setDoc(doc);
        pipeline.setSessionId(doc.getSessionId());
        new ResultProjectionOrchestrator().projectAll(pipeline);

        var results = pipeline.getResults();
        assertEquals("7", results.getJudgment().getIssueRevision());
        assertEquals("7", results.getLawApply().getIssueRevision());
        assertEquals("7", results.getOpinion().getIssueRevision());
        assertEquals("7", results.getEvidence().getIssueRevision());
        assertEquals("7", results.getExtend().getIssueRevision());
        assertEquals(List.of("issue-1"), results.getJudgment().getIssueIds());
        assertEquals(IssueConclusion.ConclusionType.CONDITIONAL.name(),
                results.getOpinion().getSections().get(0).get("conclusionType"));
        assertTrue(results.getOpinion().getSections().get(0).toString().contains("CLAIMANT"));
        assertTrue(results.getOpinion().getSections().get(0).toString().contains("RESPONDENT"));
        assertTrue(results.getOpinion().getSections().get(0).toString().contains("核验验收记录"));
        assertEquals(1, results.getLawApply().getStatutes().size());
        assertFalse(mapper.writeValueAsString(results).contains("law-unresolved"));
        assertTrue(results.getExtend().getItems().stream()
                .allMatch(item -> !item.containsKey("conclusionType")
                        && item.containsKey("question")
                        && item.containsKey("answer")
                        && item.containsKey("action")
                        && String.valueOf(item.get("answer")).contains("待进一步")));
        assertEquals("7", doc.getResultProjectionRevision());
        assertEquals(Set.of("7"), java.util.stream.Stream.of(
                results.getJudgment().getIssueRevision(),
                results.getLawApply().getIssueRevision(),
                results.getOpinion().getIssueRevision(),
                results.getEvidence().getIssueRevision(),
                results.getExtend().getIssueRevision()).collect(java.util.stream.Collectors.toSet()));
        assertTrue(List.of(
                        results.getJudgment().getCanonicalIds(),
                        results.getLawApply().getCanonicalIds(),
                        results.getOpinion().getCanonicalIds(),
                        results.getEvidence().getCanonicalIds(),
                        results.getExtend().getCanonicalIds())
                .stream().allMatch(ids -> ids.contains("issue-1")));
    }

    @Test
    void rejectsStaleConclusionBeforeAnyProjection() {
        var doc = EvidenceMatrixProjectorTest.document();
        doc.getIssueConclusions().get(0).setRevision("6");

        IllegalStateException error = assertThrows(
                IllegalStateException.class, () -> IssueConclusionProjectionContext.from(doc));

        assertTrue(error.getMessage().startsWith("STALE_RESULT:"));
    }

    @Test
    void resultCompilerSerializesOnlyTheClosedProjectionContext() {
        var doc = EvidenceMatrixProjectorTest.document();
        CaseAnalysisContext pipeline = new CaseAnalysisContext();
        pipeline.setDoc(doc);

        String json = new CaseContextCompiler(mapper).compileResult("P06", pipeline).getPayloadJson();

        assertTrue(json.contains("P06-ISSUE-CONCLUSION-PROJECTION-V1"));
        assertTrue(json.contains("\"issueRevision\":\"7\""));
        assertFalse(json.contains("RAW_ORGANIZE_FULL_TEXT"));
        assertFalse(json.contains("attachmentFactPacks"));
        assertFalse(json.contains("sync"));
    }

    @Test
    void readinessRejectsFactLedgerAndEvidenceSnapshotRevisionMismatch() {
        var staleFactDoc = EvidenceMatrixProjectorTest.document();
        staleFactDoc.getOrganize().getPropositions().get(0).setRevision("2");
        IllegalStateException staleFact = assertThrows(
                IllegalStateException.class, () -> IssueConclusionProjectionContext.from(staleFactDoc));
        assertTrue(staleFact.getMessage().contains("prop-strong"));
        assertTrue(staleFact.getMessage().contains("factRevision"));

        var staleEvidenceDoc = EvidenceMatrixProjectorTest.document();
        staleEvidenceDoc.getEvidenceSnapshot().setSourceRevision("old");
        IllegalStateException staleEvidence = assertThrows(
                IllegalStateException.class, () -> IssueConclusionProjectionContext.from(staleEvidenceDoc));
        assertTrue(staleEvidence.getMessage().contains("EvidenceSnapshot.sourceRevision"));
    }

    @Test
    void step3PreflightAllowsFreshP05WithoutEvidenceSnapshotButFullProjectionDoesNot() {
        var doc = EvidenceMatrixProjectorTest.document();
        doc.setEvidenceSnapshot(null);

        assertEquals(IssueConclusionProjectionContext.Readiness.READY,
                IssueConclusionProjectionContext.preflightReadiness(doc));
        assertEquals(IssueConclusionProjectionContext.Readiness.STALE_RESULT,
                IssueConclusionProjectionContext.readiness(doc));
        assertTrue(IssueConclusionProjectionContext.readinessMessage(doc).contains("EvidenceSnapshot missing"));
    }

    @Test
    void staleVerifiedAuthorityIsAnExplicitProjectionError() {
        var doc = EvidenceMatrixProjectorTest.document();
        AuthorityRef stale = authority("law-stale", AuthorityRef.ValidationStatus.VERIFIED);
        stale.setRevision("6");
        doc.setAuthorityRefs(List.of(stale));
        doc.getIssueConclusions().get(0).setAuthorityRefs(List.of("law-stale"));

        IllegalStateException error = assertThrows(
                IllegalStateException.class, () -> IssueConclusionProjectionContext.from(doc));

        assertTrue(error.getMessage().startsWith("STALE_RESULT:"));
        assertTrue(error.getMessage().contains("law-stale"));
    }

    @Test
    void p06CarriesEachConclusionStatusWithoutTreatingConditionalAsAdverse() {
        var doc = EvidenceMatrixProjectorTest.document();
        var issues = new java.util.ArrayList<>(doc.getAnalysisIssues());
        var conclusions = new java.util.ArrayList<>(doc.getIssueConclusions());
        for (IssueConclusion.ConclusionType type : List.of(
                IssueConclusion.ConclusionType.SUPPORTIVE,
                IssueConclusion.ConclusionType.ADVERSE,
                IssueConclusion.ConclusionType.UNDETERMINED)) {
            String id = "issue-" + type.name().toLowerCase();
            var issue = new com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue();
            issue.setIssueId(id);
            issue.setTitle(id);
            issue.setElementIds(List.of("element-1"));
            issue.setSessionId("session-1");
            issue.setRevision("7");
            issue.setSourceRefs(List.of(EvidenceMatrixProjectorTest.source(id, "raw")));
            issues.add(issue);
            var conclusion = new IssueConclusion();
            conclusion.setIssueId(id);
            conclusion.setConclusionType(type);
            conclusion.setConclusion(type.name());
            conclusion.setSessionId("session-1");
            conclusion.setRevision("7");
            conclusion.setSourceRefs(List.of(EvidenceMatrixProjectorTest.source(id, "raw")));
            conclusions.add(conclusion);
        }
        doc.setAnalysisIssues(issues);
        doc.setIssueConclusions(conclusions);
        CaseAnalysisContext pipeline = new CaseAnalysisContext();
        pipeline.setDoc(doc);

        new ResultProjectionOrchestrator().projectTab(pipeline, ResultProjectionTab.P06);

        var scopes = pipeline.getResults().getJudgment().getConclusionScopes();
        assertEquals(4, scopes.size());
        assertEquals(Set.of("SUPPORTIVE", "ADVERSE", "CONDITIONAL", "UNDETERMINED"),
                scopes.stream().map(row -> String.valueOf(row.get("conclusionType")))
                        .collect(java.util.stream.Collectors.toSet()));
        assertFalse(pipeline.getResults().getJudgment().getUnfavorableFactors().stream()
                .anyMatch(value -> value.contains("[CONDITIONAL]")));
    }

    @Test
    void emptyLedgerSourceRefsStillGroundEachResultRow() {
        var doc = EvidenceMatrixProjectorTest.document();
        doc.getIssueConclusions().get(0).setSourceRefs(List.of());
        doc.getAnalysisIssues().get(0).setSourceRefs(List.of());
        doc.getOrganize().getElements().forEach(element -> element.setSourceRefs(List.of()));
        doc.getOrganize().getPropositions().forEach(proposition -> proposition.setSourceRefs(List.of()));

        CaseAnalysisContext pipeline = new CaseAnalysisContext();
        pipeline.setDoc(doc);
        pipeline.setSessionId(doc.getSessionId());
        new ResultProjectionOrchestrator().projectAll(pipeline);

        var section = pipeline.getResults().getOpinion().getSections().get(0);
        assertFalse(((List<?>) section.get("canonicalIds")).isEmpty());
        assertFalse(((List<?>) section.get("sourceRefs")).isEmpty());
        assertFalse(pipeline.getResults().getOpinion().getSourceIds().isEmpty());
        assertFalse(pipeline.getResults().getJudgment().getConclusionScopes().isEmpty());
        assertFalse(pipeline.getResults().getJudgment().getSourceIds().isEmpty());
        assertTrue(pipeline.getResults().getOpinion().getSections().get(0).toString().contains("风险")
                || pipeline.getResults().getOpinion().getTitle().contains("待核"));
    }

    private static AuthorityRef authority(String id, AuthorityRef.ValidationStatus status) {
        AuthorityRef ref = new AuthorityRef();
        ref.setRetrievalHitId(id);
        ref.setAuthorityType(AuthorityRef.AuthorityType.NORMATIVE);
        ref.setTitle("中华人民共和国民法典");
        ref.setArticleOrCaseNo("第五百零九条");
        ref.setIssueIds(List.of("issue-1"));
        ref.setValidationStatus(status);
        ref.setSessionId("session-1");
        ref.setRevision("7");
        ref.setSourceRefs(List.of(EvidenceMatrixProjectorTest.source(id, "法条全文不得进入结果上下文")));
        return ref;
    }
}
