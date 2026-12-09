package com.moonligh.caseanalysis.service.caseanalysis.tool;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import com.moonligh.caseanalysis.infra.rag.DualPathLegalRagService;
import com.moonligh.caseanalysis.infra.rag.RetrievalBudget;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.CaseQueryComposer;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.LegalRetrievalPlanner;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.LegalIssueClassifier;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.RuleBasedQueryPlanFactory;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.ModelAssistedQueryPlanFactory;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.RetrievalPlanPolicy;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class LegalRetrievalToolsDisputeBudgetTest {

    @Mock
    private DualPathLegalRagService dualPathLegalRagService;

    @Mock
    private CaseQueryComposer caseQueryComposer;

    @Test
    void retrieveUsesDisputeBudgetSoHistoricalAndSameCourtStayOff() {
        PkuLawProperties props = new PkuLawProperties();
        props.setHistoricalStatuteSupplementEnabled(true);
        props.setStatuteCaseParallel(false);
        LegalRetrievalPlanner planner = new LegalRetrievalPlanner(
                new LegalIssueClassifier(),
                new RuleBasedQueryPlanFactory(caseQueryComposer),
                new ModelAssistedQueryPlanFactory(null),
                new RetrievalPlanPolicy());
        LegalRetrievalTools tools = new LegalRetrievalTools(
                dualPathLegalRagService, props, caseQueryComposer, planner, new ObjectMapper());

        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setFacts(List.of("2022年7月11日签订买卖合同"));
        doc.setOrganize(organize);
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("2022年7月11日签订合同，项目方未付款");
        doc.setSync(sync);
        CaseDisputeItem dispute = new CaseDisputeItem();
        dispute.setTitle("管辖权异议是否成立");
        dispute.setRetrievalQuery("管辖权异议");

        when(caseQueryComposer.statuteQuery(any(), any(), any())).thenReturn("法规query");
        when(caseQueryComposer.similarCaseQuery(any(), any())).thenReturn("类案query");
        when(dualPathLegalRagService.searchStatutesDual(eq("法规query"), eq(List.of()), any(), any()))
                .thenReturn(List.of());
        when(dualPathLegalRagService.searchCasesDual(eq("类案query"), eq(List.of()), eq(doc), eq("类案query"), any()))
                .thenReturn(List.of());

        tools.retrieve(doc, dispute, "both");

        verify(dualPathLegalRagService).searchStatutesDual(
                eq("法规query"), eq(List.of()), eq(RetrievalBudget.disputeElaborate()), any());
        verify(dualPathLegalRagService).searchCasesDual(
                eq("类案query"), eq(List.of()), eq(doc), eq("类案query"), eq(RetrievalBudget.disputeElaborate()));
    }
}
