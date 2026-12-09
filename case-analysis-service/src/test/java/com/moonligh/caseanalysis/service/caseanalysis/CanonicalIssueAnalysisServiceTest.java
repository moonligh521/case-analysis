package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.Importance;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.IssueCandidateLibrary;
import com.moonligh.caseanalysis.service.caseanalysis.opinion.IssueConclusionCompiler;
import com.moonligh.caseanalysis.service.caseanalysis.research.AuthorityRefVerifier;
import com.moonligh.caseanalysis.service.caseanalysis.research.ResearchQuestionFactory;
import java.util.List;
import org.junit.jupiter.api.Test;

class CanonicalIssueAnalysisServiceTest {

    private final CanonicalIssueAnalysisService service = new CanonicalIssueAnalysisService(
            new IssueCandidateLibrary(),
            new ResearchQuestionFactory(),
            new AuthorityRefVerifier(),
            new IssueConclusionCompiler());

    @Test
    void persistsCanonicalIssueResearchAuthorityAndConclusionAtCurrentRevision() {
        CaseAnalysisSessionDocument doc = session();

        service.compileCurrentRevision(doc);

        assertFalse(doc.getAnalysisIssues().isEmpty());
        assertFalse(doc.getResearchQuestions().isEmpty());
        assertTrue(doc.getAuthorityRefs().isEmpty(), "没有 VERIFIED 命中时不得写 AuthorityRef");
        assertEquals(doc.getAnalysisIssues().size(), doc.getIssueConclusions().size());
        assertTrue(doc.getIssueConclusions().stream()
                .allMatch(c -> "8".equals(c.getRevision())
                        && c.getConclusionType() != IssueConclusion.ConclusionType.SUPPORTIVE));
    }

    @Test
    void p04MappingAndP05ProjectionPreserveExistingElaborationAndDisplayFields() {
        CaseAnalysisSessionDocument doc = session();
        CaseDisputeItem existing = new CaseDisputeItem();
        existing.setId("display-1");
        existing.setTitle("付款条件");
        existing.setFactBasis("原始事实依据");
        existing.setRetrievalQuery("原始检索词");
        existing.setPaymentPhaseNos(List.of("P1"));
        existing.setOpenConditions(List.of("待核验收"));
        existing.setDisputeType("FACT");
        existing.setPriority(17);
        existing.setElaboration("真实P05阐述");
        doc.setDisputes(new java.util.ArrayList<>(List.of(existing)));

        service.prepareP04(doc, doc.getDisputes());
        service.compileP05(doc, doc.getDisputes());

        assertEquals("display-1", existing.getId());
        assertEquals("原始事实依据", existing.getFactBasis());
        assertEquals("原始检索词", existing.getRetrievalQuery());
        assertEquals(List.of("P1"), existing.getPaymentPhaseNos());
        assertEquals(List.of("待核验收"), existing.getOpenConditions());
        assertEquals("FACT", existing.getDisputeType());
        assertEquals(17, existing.getPriority());
        assertEquals("真实P05阐述", existing.getElaboration());
        assertTrue(existing.getCanonicalIssueId() != null && !existing.getCanonicalIssueId().isBlank());
        assertTrue(existing.getConclusionType() != null && !existing.getConclusionType().isBlank());
        IssueConclusion compiled = doc.getIssueConclusions().stream()
                .filter(c -> c.getIssueId().equals(existing.getCanonicalIssueId()))
                .findFirst().orElseThrow();
        assertEquals("真实P05阐述", compiled.getConclusion());
        assertFalse(compiled.getPartyArguments().isEmpty());
        assertTrue(compiled.getConditions().contains("待核验收"));
    }

    @Test
    void singleIssueRegenOnlyChangesTargetAndDependentsWithoutTouchingResults() {
        CaseAnalysisSessionDocument doc = session();
        CaseAnalysisResults existingResults = new CaseAnalysisResults();
        doc.setResults(existingResults);
        service.compileCurrentRevision(doc);
        String target = doc.getAnalysisIssues().stream()
                .filter(i -> i.getDependsOnIssueIds().isEmpty())
                .findFirst().orElseThrow().getIssueId();
        List<IssueConclusion> before = List.copyOf(doc.getIssueConclusions());

        service.regenerateIssue(doc, target);

        assertSame(existingResults, doc.getResults(), "P06–P11 成果不得在 Task4 单争点重算中投影或清空");
        assertEquals(before.size(), doc.getIssueConclusions().size());
        assertTrue(doc.getIssueConclusions().stream().allMatch(c ->
                before.stream().anyMatch(old -> old.getIssueId().equals(c.getIssueId()))));
    }

    @Test
    void humanAddDisableAndMergeUpdateOnlyCanonicalIssueLayer() {
        CaseAnalysisSessionDocument doc = session();
        CaseAnalysisResults existingResults = new CaseAnalysisResults();
        doc.setResults(existingResults);
        service.compileCurrentRevision(doc);
        AnalysisIssue added = service.addUserIssue(
                doc, "人工补充抗辩", List.of("obligation"), List.of());
        service.disableIssue(doc, added.getIssueId());
        AnalysisIssue dependent = doc.getAnalysisIssues().get(2);
        dependent.setDependsOnIssueIds(List.of(doc.getAnalysisIssues().get(0).getIssueId()));
        AnalysisIssue merged = service.mergeIssues(
                doc,
                doc.getAnalysisIssues().get(0).getIssueId(),
                doc.getAnalysisIssues().get(1).getIssueId(),
                "合并争点");

        assertEquals(AnalysisIssue.Status.INACTIVE, added.getStatus());
        assertEquals(AnalysisIssue.Status.USER_ADDED, merged.getStatus());
        assertTrue(merged.getElementIds().containsAll(List.of("formation", "obligation")));
        AnalysisIssue redirected = doc.getAnalysisIssues().stream()
                .filter(issue -> issue.getIssueId().equals(dependent.getIssueId())).findFirst().orElseThrow();
        assertTrue(redirected.getDependsOnIssueIds().contains(merged.getIssueId()));
        assertFalse(redirected.getDependsOnIssueIds().contains(doc.getAnalysisIssues().get(0).getIssueId()));
        assertSame(existingResults, doc.getResults());
    }

    @Test
    void mergeContractsDependencyRelatedNodesWithoutSelfLoop() {
        CaseAnalysisSessionDocument doc = session();
        service.compileCurrentRevision(doc);
        AnalysisIssue left = doc.getAnalysisIssues().get(0);
        AnalysisIssue right = doc.getAnalysisIssues().get(1);
        right.setDependsOnIssueIds(new java.util.ArrayList<>(List.of(left.getIssueId())));

        AnalysisIssue merged = service.mergeIssues(doc, left.getIssueId(), right.getIssueId(), "收缩争点");

        assertFalse(merged.getDependsOnIssueIds().contains(merged.getIssueId()));
        assertFalse(merged.getDependsOnIssueIds().contains(left.getIssueId()));
        assertFalse(merged.getDependsOnIssueIds().contains(right.getIssueId()));
        assertTrue(doc.getAnalysisIssues().stream()
                .filter(issue -> issue.getStatus() == AnalysisIssue.Status.ACTIVE
                        || issue.getStatus() == AnalysisIssue.Status.USER_ADDED)
                .noneMatch(issue -> issue.getDependsOnIssueIds().contains(left.getIssueId())
                        || issue.getDependsOnIssueIds().contains(right.getIssueId())));
    }

    @Test
    void contractsDeliveryAndQualityAcrossInternalPathWithoutCycle() {
        CaseAnalysisSessionDocument doc = dependencyChainSession();

        AnalysisIssue merged = service.mergeIssues(
                doc, "GOODS_DELIVERY", "QUALITY_OBJECTION_WARRANTY", "交付质量合并");

        AnalysisIssue acceptance = serviceIssue(doc, "INSPECTION_ACCEPTANCE");
        AnalysisIssue breach = serviceIssue(doc, "BREACH");
        assertTrue(merged.getDependsOnIssueIds().isEmpty());
        assertEquals(List.of(merged.getIssueId()), acceptance.getDependsOnIssueIds());
        assertEquals(List.of(merged.getIssueId()), breach.getDependsOnIssueIds());
        assertFalse(acceptance.getDependsOnIssueIds().contains("QUALITY_OBJECTION_WARRANTY"));
    }

    @Test
    void contractsBreachAndLiabilityAndPreservesExternalPredecessor() {
        CaseAnalysisSessionDocument doc = dependencyChainSession();

        AnalysisIssue merged = service.mergeIssues(
                doc, "BREACH", "LIABILITY_SCOPE", "违约责任合并");

        assertEquals(List.of("QUALITY_OBJECTION_WARRANTY"), merged.getDependsOnIssueIds());
        assertFalse(merged.getDependsOnIssueIds().contains(merged.getIssueId()));
        assertEquals(4, doc.getIssueConclusions().size());
    }

    @Test
    void revisionAdvanceStalesOldObjectsAndRebindsEveryCanonicalRow() {
        CaseAnalysisSessionDocument doc = session();
        service.compileCurrentRevision(doc);
        AnalysisIssue old = doc.getAnalysisIssues().get(0);
        doc.setIssueRevision(9L);

        service.rebindAfterRevisionAdvance(doc, old.getIssueId());

        assertEquals(AnalysisIssue.Status.STALE, old.getStatus());
        assertTrue(doc.getAnalysisIssues().stream().allMatch(row -> "9".equals(row.getRevision())));
        assertTrue(doc.getResearchQuestions().stream().allMatch(row -> "9".equals(row.getRevision())));
        assertTrue(doc.getAuthorityRefs().stream().allMatch(row -> "9".equals(row.getRevision())));
        assertTrue(doc.getIssueConclusions().stream().allMatch(row -> "9".equals(row.getRevision())));
    }

    @Test
    void savedDraftUpdatesDisablesAddsAndMergesCanonicalIssuesWithoutClearingThem() {
        CaseAnalysisSessionDocument doc = session();
        service.compileCurrentRevision(doc);
        List<AnalysisIssue> original = List.copyOf(doc.getAnalysisIssues());
        CaseDisputeItem update = new CaseDisputeItem();
        update.setId("display-update");
        update.setCanonicalIssueId(original.get(0).getIssueId());
        update.setTitle("人工修订的问题？");
        CaseDisputeItem merge = new CaseDisputeItem();
        merge.setId("display-merge");
        merge.setTitle("合并后的问题？");
        merge.setCanonicalOperation("MERGE");
        merge.setMergeSourceCanonicalIssueIds(List.of(
                original.get(1).getIssueId(), original.get(2).getIssueId()));
        CaseDisputeItem added = new CaseDisputeItem();
        added.setId("display-new");
        added.setTitle("新增用户争点？");
        added.setFactIds(List.of("fact-payment"));
        doc.getOrganize().getElements().get(1).setSupportingFactIds(List.of("fact-payment"));

        service.applySavedDisputes(doc, List.of(update, merge, added));

        assertEquals("人工修订的问题？", serviceIssue(doc, original.get(0).getIssueId()).getTitle());
        assertTrue(doc.getAnalysisIssues().stream().anyMatch(i ->
                i.getStatus() == AnalysisIssue.Status.USER_ADDED && "新增用户争点？".equals(i.getTitle())));
        assertNotNull(merge.getCanonicalIssueId());
        assertTrue(doc.getResearchQuestions().stream().anyMatch(q ->
                q.getIssueIds().stream().anyMatch(id -> id.equals(added.getCanonicalIssueId()))));
        assertFalse(doc.getAnalysisIssues().isEmpty());
    }

    @Test
    void compilesDependencyDagIndependentOfIssuePackOrder() {
        assertDependencyDowngrade("acceptance", "trigger");
        assertDependencyDowngrade("service-performance", "breach");
    }

    @Test
    void titleOnlyUserIssueCreatesResearchAndUndeterminedConclusion() {
        CaseAnalysisSessionDocument doc = session();
        service.compileCurrentRevision(doc);
        CaseDisputeItem titleOnly = new CaseDisputeItem();
        titleOnly.setId("display-title-only");
        titleOnly.setTitle("是否存在抵销抗辩");

        service.applySavedDisputes(doc, List.of(titleOnly));

        AnalysisIssue issue = serviceIssue(doc, titleOnly.getCanonicalIssueId());
        assertEquals(AnalysisIssue.Status.USER_ADDED, issue.getStatus());
        assertTrue(issue.getElementIds().isEmpty());
        assertTrue(doc.getResearchQuestions().stream().anyMatch(q -> q.getIssueIds().contains(issue.getIssueId())));
        IssueConclusion conclusion = doc.getIssueConclusions().stream()
                .filter(c -> c.getIssueId().equals(issue.getIssueId())).findFirst().orElseThrow();
        assertEquals(IssueConclusion.ConclusionType.UNDETERMINED, conclusion.getConclusionType());
        assertTrue(conclusion.getConditions().stream().anyMatch(value -> value.contains("挂接")));
    }

    @Test
    void parsesStructuredArgumentsConditionsAndActionsFromP05Elaboration() {
        CaseAnalysisSessionDocument doc = session();
        service.compileCurrentRevision(doc);
        AnalysisIssue issue = doc.getAnalysisIssues().get(0);
        CaseDisputeItem display = new CaseDisputeItem();
        display.setCanonicalIssueId(issue.getIssueId());
        display.setElaboration("原告：验收完成；被告：验收资料不完整；条件：核对签章；下一步：调取验收原件");

        service.compileP05(doc, List.of(display));

        IssueConclusion conclusion = doc.getIssueConclusions().stream()
                .filter(c -> c.getIssueId().equals(issue.getIssueId())).findFirst().orElseThrow();
        assertEquals("验收完成", conclusion.getPartyArguments().get("CLAIMANT"));
        assertEquals("验收资料不完整", conclusion.getPartyArguments().get("RESPONDENT"));
        assertTrue(conclusion.getConditions().contains("核对签章"));
        assertTrue(conclusion.getNextActions().contains("调取验收原件"));
    }

    private void assertDependencyDowngrade(String prerequisiteId, String downstreamId) {
        CaseAnalysisSessionDocument doc = session();
        AnalysisElement prerequisiteElement = element(prerequisiteId, prerequisiteId, SupportStatus.SUPPORTED);
        AnalysisElement downstreamElement = element(downstreamId, downstreamId, SupportStatus.SUPPORTED);
        doc.getOrganize().setElements(List.of(prerequisiteElement, downstreamElement));
        AnalysisIssue prerequisite = canonicalIssue(prerequisiteId, prerequisiteElement.getElementId(), List.of());
        AnalysisIssue downstream = canonicalIssue(
                downstreamId, downstreamElement.getElementId(), List.of(prerequisiteId));
        doc.setAnalysisIssues(new java.util.ArrayList<>(List.of(downstream, prerequisite)));
        com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion prerequisiteRq =
                researchQuestion("rq-" + prerequisiteId, prerequisiteId,
                        com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion.CoverageStatus.NO_AUTHORITY);
        com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion downstreamRq =
                researchQuestion("rq-" + downstreamId, downstreamId,
                        com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion.CoverageStatus.COMPLETE);
        doc.setResearchQuestions(new java.util.ArrayList<>(List.of(downstreamRq, prerequisiteRq)));
        com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef law =
                new com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef();
        law.setRetrievalHitId("law-" + downstreamId);
        law.setRqId(downstreamRq.getRqId());
        law.setIssueIds(List.of(downstreamId));
        law.setAuthorityType(com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef.AuthorityType.NORMATIVE);
        law.setValidationStatus(com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef.ValidationStatus.VERIFIED);
        law.setRevision("8");
        doc.setAuthorityRefs(new java.util.ArrayList<>(List.of(law)));

        service.compileP05(doc, List.of());

        assertEquals(IssueConclusion.ConclusionType.CONDITIONAL,
                doc.getIssueConclusions().stream().filter(c -> downstreamId.equals(c.getIssueId()))
                        .findFirst().orElseThrow().getConclusionType());
    }

    private static AnalysisIssue canonicalIssue(String id, String elementId, List<String> dependencies) {
        AnalysisIssue issue = new AnalysisIssue();
        issue.setIssueId(id);
        issue.setTitle(id + "？");
        issue.setElementIds(List.of(elementId));
        issue.setDependsOnIssueIds(dependencies);
        issue.setStatus(AnalysisIssue.Status.ACTIVE);
        issue.setDecisionImpact(AnalysisIssue.DecisionImpact.CRITICAL);
        issue.setRevision("8");
        return issue;
    }

    private static com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion researchQuestion(
            String rqId,
            String issueId,
            com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion.CoverageStatus coverage) {
        var rq = new com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion();
        rq.setRqId(rqId);
        rq.setIssueIds(List.of(issueId));
        rq.setPriority(com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion.Priority.CRITICAL);
        rq.setType(com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion.Type.PRIMARY);
        rq.setExpectedAuthorityType(
                com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion.ExpectedAuthorityType.NORMATIVE);
        rq.setCoverageStatus(coverage);
        rq.setRevision("8");
        return rq;
    }

    private static AnalysisIssue serviceIssue(CaseAnalysisSessionDocument doc, String id) {
        return doc.getAnalysisIssues().stream().filter(i -> id.equals(i.getIssueId())).findFirst().orElseThrow();
    }

    private static CaseAnalysisSessionDocument session() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setLedgerFactRevision("5");
        organize.setScenarioType("CONTRACT");
        organize.setElements(List.of(
                element("formation", "FORMATION", SupportStatus.SUPPORTED),
                element("obligation", "PRIMARY_OBLIGATION", SupportStatus.UNKNOWN),
                element("trigger", "OBLIGATION_TRIGGER", SupportStatus.UNKNOWN)));
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("session-1");
        doc.setFactRevision(5L);
        doc.setIssueRevision(8L);
        doc.setOrganize(organize);
        return doc;
    }

    private static CaseAnalysisSessionDocument dependencyChainSession() {
        CaseAnalysisSessionDocument doc = session();
        List<String> ids = List.of(
                "GOODS_DELIVERY", "INSPECTION_ACCEPTANCE", "QUALITY_OBJECTION_WARRANTY",
                "BREACH", "LIABILITY_SCOPE");
        doc.getOrganize().setElements(ids.stream()
                .map(id -> element("element-" + id, id, SupportStatus.SUPPORTED)).toList());
        List<AnalysisIssue> issues = new java.util.ArrayList<>();
        String predecessor = null;
        for (String id : ids) {
            AnalysisIssue issue = canonicalIssue(
                    id, "element-" + id, predecessor == null ? List.of() : List.of(predecessor));
            issue.setElementCodes(List.of(id));
            issues.add(issue);
            predecessor = id;
        }
        doc.setAnalysisIssues(issues);
        doc.setResearchQuestions(new java.util.ArrayList<>());
        doc.setAuthorityRefs(new java.util.ArrayList<>());
        doc.setIssueConclusions(new java.util.ArrayList<>());
        return doc;
    }

    private static AnalysisElement element(String id, String code, SupportStatus status) {
        AnalysisElement element = new AnalysisElement();
        element.setElementId(id);
        element.setElementCode(code);
        element.setName(code);
        element.setDomain("CONTRACT");
        element.setImportance(Importance.CRITICAL);
        element.setSupportStatus(status);
        return element;
    }
}
