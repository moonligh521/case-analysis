package com.moonligh.caseanalysis.infra.rag;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.CaseHitRanker;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.CaseQueryComposer;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.SameCourtCaseRetrievalService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DualPathLegalRagServiceDisputeBudgetTest {

    @Mock
    private LegalRagService legalRagService;

    @Mock
    private SameCourtCaseRetrievalService sameCourtCaseRetrievalService;

    @Mock
    private CaseQueryComposer caseQueryComposer;

    private DualPathLegalRagService dualPath;

    @BeforeEach
    void setUp() {
        RagProperties ragProperties = new RagProperties();
        ragProperties.setDualPathEnabled(true);
        ragProperties.setStatuteTopK(5);
        ragProperties.setStatuteMergeMultiplier(2);
        ragProperties.setCaseTopK(3);
        ragProperties.setCaseMergeMultiplier(2);
        PkuLawProperties pku = new PkuLawProperties();
        dualPath = new DualPathLegalRagService(
                legalRagService,
                ragProperties,
                new StatuteClaimAwareRanker(),
                pku,
                new CaseHitRanker(pku),
                caseQueryComposer,
                sameCourtCaseRetrievalService);
    }

    @Test
    void disputeBudgetSkipsHistoricalAndHardCapsStatutesAfterRank() {
        when(legalRagService.searchStatutes(anyString())).thenReturn(statutes(8));

        List<DocumentPanelItem> out = dualPath.searchStatutesDual(
                "合同款支付时间是否逾期 案由：买卖合同纠纷",
                List.of(),
                RetrievalBudget.disputeElaborate(),
                LocalDate.of(2022, 7, 11));

        assertEquals(RetrievalBudget.DISPUTE_STATUTE_KEEP, out.size());
        verify(legalRagService, never()).searchStatutesIncludingHistoricalCandidates(any(), any());
    }

    @Test
    void disputeBudgetSkipsSameCourtAndHardCapsCasesAfterRank() {
        when(legalRagService.searchCases(anyString())).thenReturn(cases(6));

        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        doc.setOrganize(organize);
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setCourt("北京市海淀区人民法院");
        doc.setSync(sync);

        List<DocumentPanelItem> out = dualPath.searchCasesDual(
                "买卖合同 欠款",
                List.of(),
                doc,
                "买卖合同 欠款",
                RetrievalBudget.disputeElaborate());

        assertEquals(RetrievalBudget.DISPUTE_CASE_KEEP, out.size());
        verify(sameCourtCaseRetrievalService, never()).retrieveForSimilarCases(any());
        assertTrue(out.stream().noneMatch(c -> "北大法宝检索结果".equals(c.getTitle())));
    }

    private static List<DocumentPanelItem> statutes(int n) {
        List<DocumentPanelItem> out = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            out.add(DocumentPanelItem.statute("民法典", "第" + i + "条", "买受人应当支付价款 " + i, null));
        }
        return out;
    }

    private static List<DocumentPanelItem> cases(int n) {
        List<DocumentPanelItem> out = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            DocumentPanelItem item = DocumentPanelItem.referenceCase(
                    i == 6 ? "北大法宝检索结果" : "某买卖欠款案" + i,
                    "(2024)京01民终" + i + "号",
                    i == 6 ? "无关键事实" : "买卖合同货款验收欠付 " + i,
                    null);
            item.setCauseName("买卖合同纠纷");
            out.add(item);
        }
        return out;
    }
}
