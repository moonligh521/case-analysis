package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSyncProperties;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.CaseQueryComposer;
import java.util.List;
import org.junit.jupiter.api.Test;

class CaseAnalysisSupportTest {

    private final CaseAnalysisSupport support = newSupport();

    private static CaseAnalysisSupport newSupport() {
        PkuLawProperties props = new PkuLawProperties();
        CaseQueryComposer composer = new CaseQueryComposer(props);
        return new CaseAnalysisSupport(new SyncPayloadAssembler(new CaseAnalysisSyncProperties()), composer);
    }

    @Test
    void buildRagPrimaryUsesSummaryAndCauseWithoutCourtJudge() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("原告主张货款未付");
        sync.setCourt("太原市中级人民法院");
        sync.setJudge("张某");
        doc.setSync(sync);
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        doc.setOrganize(organize);

        String q = support.buildRagPrimary(doc);
        assertTrue(q.contains("原告主张货款未付") || q.contains("民事纠纷"));
        assertTrue(q.contains("买卖合同纠纷"));
        assertFalse(q.contains("太原市中级人民法院"));
        assertFalse(q.contains("张某"));
    }

    @Test
    void buildSimilarCasePrimaryIncludesStructuredSections() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setFacts(List.of("欠付到货款"));
        doc.setOrganize(organize);
        CaseDisputeItem d = new CaseDisputeItem();
        d.setTitle("验收是否合格");
        d.setRetrievalQuery("验收合格");
        doc.setDisputes(List.of(d));

        String q = support.buildSimilarCasePrimary(doc);
        assertTrue(q.contains("案由："));
        assertTrue(q.contains("关键事实："));
    }

    @Test
    void enrichRetrievalQueryAppendsCauseOnly() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setCourt("太原中院");
        doc.setSync(sync);
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        doc.setOrganize(organize);

        String q = support.enrichRetrievalQuery("合同成立 价款支付", doc);
        assertTrue(q.startsWith("合同成立 价款支付"));
        assertTrue(q.contains("买卖合同纠纷"));
        assertFalse(q.contains("太原中院"));
    }

    @Test
    void fillJudgmentEmptyHitsUsesNoDataHint() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getJudgment().setNote("胜诉概率90%");
        support.fillJudgmentSimilarCases(results, List.of());
        assertEquals("暂无统计样本，仅列检索命中类案参考；禁止输出胜诉概率或法官倾向。", results.getJudgment().getNote());
        assertTrue(results.getJudgment().getSimilarCases().isEmpty());
    }

    @Test
    void fillJudgmentHitsUsesCaseReferenceNotWinRate() {
        DocumentPanelItem hit = DocumentPanelItem.referenceCase("某买卖案", "（2023）晋01民初1号", "供货", null);
        hit.setCourt("太原中院");
        hit.setDecisionDate("2023-06-01");
        hit.setJudgmentResult("支持货款");
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getJudgment().setNote("胜诉率80%");
        results.getJudgment().setSupportingFactors(List.of("有合同"));
        support.fillJudgmentSimilarCases(results, List.of(hit));
        assertEquals("类案参考，非胜诉概率或法官倾向预测；样本数=1（检索命中，非全库统计）", results.getJudgment().getNote());
        assertEquals(1, results.getJudgment().getSimilarCases().size());
        assertEquals("（2023）晋01民初1号", results.getJudgment().getSimilarCases().get(0).get("caseNo"));
        assertEquals(List.of("有合同"), results.getJudgment().getSupportingFactors());
    }

    @Test
    void fillLawApplyCopiesEffectivenessAndArticle() {
        DocumentPanelItem statute = DocumentPanelItem.statute(
                "民法典", "第五百七十七条",
                "当事人一方不履行合同义务或者履行合同义务不符合约定的，应当承担继续履行、采取补救措施或者赔偿损失等违约责任。", null);
        statute.setEffectiveness("现行有效");
        CaseAnalysisResults results = new CaseAnalysisResults();
        support.fillLawApplyFromHits(results, List.of(statute), List.of());
        assertEquals("现行有效", results.getLawApply().getStatutes().get(0).get("effectiveness"));
        assertEquals("第五百七十七条", results.getLawApply().getStatutes().get(0).get("articleNo"));
    }

    @Test
    void manualFactRevisionMakesPublishedResultsStale() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setFactRevision(2L);
        doc.setOrganizeRev(4L);
        doc.setResultsOrganizeRev(4L);
        doc.setResults(new CaseAnalysisResults());

        support.advanceFactRevision(doc);

        assertEquals(3L, doc.getFactRevision());
        assertTrue(support.resultsStale(doc));
    }
}
