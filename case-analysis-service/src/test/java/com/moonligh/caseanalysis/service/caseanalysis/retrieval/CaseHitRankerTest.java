package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.document.res.CaseStaff;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CaseHitRankerTest {

    @Test
    void rerankDisabledReturnsOriginalOrder() {
        PkuLawProperties props = new PkuLawProperties();
        props.setCaseRerankEnabled(false);
        CaseHitRanker ranker = new CaseHitRanker(props);
        List<DocumentPanelItem> hits = List.of(
                referenceCase("A", "买卖合同纠纷", "太原中院"),
                referenceCase("B", "民间借贷纠纷", "北京高院"));
        List<DocumentPanelItem> out = ranker.rerank(doc(), hits, "货款 验收");
        assertEquals(2, out.size());
        assertEquals("A", out.get(0).getTitle());
        assertEquals("B", out.get(1).getTitle());
    }

    @Test
    void causeHardFilterRemovesMismatchedCause() {
        PkuLawProperties props = new PkuLawProperties();
        props.setCaseRerankEnabled(true);
        props.setCaseCauseHardFilter(true);
        CaseHitRanker ranker = new CaseHitRanker(props);
        List<DocumentPanelItem> hits = new ArrayList<>(List.of(
                referenceCase("借贷案", "民间借贷纠纷", "北京高院"),
                referenceCase("买卖案", "买卖合同纠纷", "太原中院")));
        List<DocumentPanelItem> out = ranker.rerank(doc(), hits, "货款 验收 欠付");
        assertEquals(1, out.size());
        assertEquals("买卖案", out.get(0).getTitle());
    }

    @Test
    void courtBoostPrefersSameCourtWhenConfigured() {
        PkuLawProperties props = new PkuLawProperties();
        props.setCaseRerankEnabled(true);
        props.setCaseCauseHardFilter(false);
        props.setCaseRerankCourtBoost(0.5);
        props.setCaseRerankJudgeBoost(0);
        props.setCaseSameCourtQuota(0);
        CaseHitRanker ranker = new CaseHitRanker(props);
        DocumentPanelItem local = referenceCase("本地案", "买卖合同纠纷", "太原市中级人民法院");
        local.setSummary("货款");
        DocumentPanelItem remote = referenceCase("外地案", "买卖合同纠纷", "上海市第一中级人民法院");
        remote.setSummary("货款");
        List<DocumentPanelItem> out = ranker.rerank(doc(), List.of(remote, local), "货款");
        assertEquals("本地案", out.get(0).getTitle());
    }

    @Test
    void judgeBoostPrefersSameJudgeOverSameCourtOnly() {
        PkuLawProperties props = new PkuLawProperties();
        props.setCaseRerankEnabled(true);
        props.setCaseCauseHardFilter(false);
        props.setCaseRerankCourtBoost(0.35);
        props.setCaseRerankJudgeBoost(0.5);
        props.setCaseSameCourtQuota(0);
        CaseHitRanker ranker = new CaseHitRanker(props);
        DocumentPanelItem sameCourt = referenceCase("同院案", "买卖合同纠纷", "太原市中级人民法院");
        sameCourt.setSummary("货款");
        sameCourt.setStaff(List.of(CaseStaff.of(CaseStaff.ROLE_PRESIDING, "李四")));
        DocumentPanelItem sameJudge = referenceCase("同法官案", "买卖合同纠纷", "太原市中级人民法院");
        sameJudge.setSummary("货款");
        sameJudge.setStaff(List.of(CaseStaff.of(CaseStaff.ROLE_PRESIDING, "张三")));
        CaseAnalysisSessionDocument session = doc();
        session.getSync().setJudge("张三");
        List<DocumentPanelItem> out = ranker.rerank(session, List.of(sameCourt, sameJudge), "货款");
        assertEquals("同法官案", out.get(0).getTitle());
    }

    @Test
    void quotaPrefersSameCourtWithinLimit() {
        PkuLawProperties props = new PkuLawProperties();
        props.setCaseRerankEnabled(true);
        props.setCaseCauseHardFilter(false);
        props.setCaseRerankCourtBoost(0.1);
        props.setCaseRerankJudgeBoost(0);
        props.setCaseSameCourtQuota(2);
        CaseHitRanker ranker = new CaseHitRanker(props);
        DocumentPanelItem local1 = referenceCase("本地1", "买卖合同纠纷", "太原市中级人民法院");
        local1.setSummary("货款验收");
        local1.setCaseNo("L1");
        DocumentPanelItem local2 = referenceCase("本地2", "买卖合同纠纷", "太原市中级人民法院");
        local2.setSummary("货款验收");
        local2.setCaseNo("L2");
        DocumentPanelItem remote = referenceCase("外地高分", "买卖合同纠纷", "上海一中院");
        remote.setSummary("货款验收欠付质保交付合同买卖");
        remote.setScore(10.0);
        remote.setCaseNo("R1");
        List<DocumentPanelItem> out = ranker.rerank(doc(), List.of(remote, local1, local2), "货款 验收", 3);
        assertEquals(3, out.size());
        long localCount = out.stream()
                .filter(i -> i.getTitle().startsWith("本地"))
                .count();
        assertEquals(2, localCount);
    }

    private static CaseAnalysisSessionDocument doc() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setCourt("太原市中级人民法院");
        doc.setSync(sync);
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setFacts(List.of("欠付到货款", "验收合格"));
        doc.setOrganize(organize);
        return doc;
    }

    private static DocumentPanelItem referenceCase(String title, String causeName, String court) {
        DocumentPanelItem item = DocumentPanelItem.referenceCase(title, "（2024）晋01民初1号", "摘要", null);
        item.setCauseName(causeName);
        item.setCourt(court);
        return item;
    }
}
