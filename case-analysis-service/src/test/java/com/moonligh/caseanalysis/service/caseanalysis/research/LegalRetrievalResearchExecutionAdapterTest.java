package com.moonligh.caseanalysis.service.caseanalysis.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.authority.AuthorityCitation;
import com.moonligh.caseanalysis.service.caseanalysis.authority.AuthorityLevel;
import com.moonligh.caseanalysis.service.caseanalysis.authority.LegalResearchSnapshot;
import com.moonligh.caseanalysis.service.caseanalysis.authority.ResolvedIssueRule;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueType;
import com.moonligh.caseanalysis.service.caseanalysis.tool.LegalRetrievalTools;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class LegalRetrievalResearchExecutionAdapterTest {

    @Test
    void rootSnapshotUsesCatalogNormativeAndStillExecutesRealCaseLeg() {
        LegalRetrievalTools tools = Mockito.mock(LegalRetrievalTools.class);
        DocumentPanelItem caseHit = DocumentPanelItem.referenceCase(
                "付款条件案例", "(2025)京01民终1号", "法院认为付款条件已经成就，应承担付款责任。", null);
        caseHit.setRetrievalHitId("case-1");
        caseHit.setCourt("北京市第一中级人民法院");
        caseHit.setDecisionDate("2025-01-01");
        when(tools.retrieve(any(), any(), eq("case"), any()))
                .thenReturn(new LegalRetrievalTools.RetrievalHits(
                        null, "", "付款条件", List.of(), List.of(caseHit)));
        LegalRetrievalResearchExecutionAdapter adapter = new LegalRetrievalResearchExecutionAdapter(tools);
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        AuthorityCitation citation = new AuthorityCitation(
                "civil-code", "article-509", "中华人民共和国民法典", "第五百零九条",
                "民法典第五百零九条", "当事人应当按照约定全面履行自己的义务，并遵循诚信原则履行通知、协助、保密等义务。",
                AuthorityLevel.A_PRIMARY, "v1", "CURRENT");
        doc.setLegalResearchSnapshot(new LegalResearchSnapshot(
                "snapshot", "s", "1", "v1",
                List.of(new ResolvedIssueRule(
                        ContractIssueType.PRICE_PAYMENT_DUE, "rule", List.of(), List.of(citation), List.of())),
                List.of(citation), List.of(), Instant.now(), 1, 0));
        ResearchQuestion question = question("OBLIGATION_TRIGGER");

        ResearchExecutionService.Batch batch = new ResearchExecutionService(
                adapter, new AuthorityRefVerifier()).execute(doc, List.of(question), "s", "1");
        assertFalse(batch.verifiedRefs().isEmpty());
        assertEquals(1, batch.verifiedRefs().stream()
                .filter(ref -> ref.getAuthorityType()
                        == com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef.AuthorityType.CASE)
                .count());
        verify(tools).retrieve(eq(doc), any(), eq("case"), any());
    }

    @Test
    void unmappedElementFallsBackToRealNormativeRetrieval() {
        LegalRetrievalTools tools = Mockito.mock(LegalRetrievalTools.class);
        when(tools.retrieve(any(), any(), eq("statute"), any()))
                .thenReturn(new LegalRetrievalTools.RetrievalHits(
                        null, "侵权规范", "", List.of(), List.of()));
        LegalRetrievalResearchExecutionAdapter adapter = new LegalRetrievalResearchExecutionAdapter(tools);
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setLegalResearchSnapshot(new LegalResearchSnapshot(
                "snapshot", "s", "1", "v1", List.of(), List.of(), List.of(), Instant.now(), 1, 0));

        adapter.searchNormative(doc, question("DANGEROUS_CONDITION"));

        verify(tools).retrieve(eq(doc), any(), eq("statute"), any());
    }

    @Test
    void adapterConvertsRuntimeAndBudgetExceptionsToSearchFailures() {
        LegalRetrievalTools tools = Mockito.mock(LegalRetrievalTools.class);
        when(tools.retrieve(any(), any(), eq("statute"), any()))
                .thenThrow(new IllegalStateException("MCP unavailable"));
        when(tools.retrieve(any(), any(), eq("case"), any()))
                .thenThrow(new IllegalStateException("research budget exhausted"));
        LegalRetrievalResearchExecutionAdapter adapter = new LegalRetrievalResearchExecutionAdapter(tools);

        assertTrue(adapter.searchNormative(new CaseAnalysisSessionDocument(), question("X")).failed());
        assertTrue(adapter.searchCases(new CaseAnalysisSessionDocument(), question("X")).budgetExceeded());
    }

    private static ResearchQuestion question(String code) {
        ResearchQuestion question = new ResearchQuestion();
        question.setRqId("rq-" + code);
        question.setIssueIds(List.of("issue-1"));
        question.setElementCodes(List.of(code));
        question.setQuery(code + "的法律适用规则");
        question.setRevision("1");
        question.setType(ResearchQuestion.Type.PRIMARY);
        question.setExpectedAuthorityType(ResearchQuestion.ExpectedAuthorityType.BOTH);
        return question;
    }
}
