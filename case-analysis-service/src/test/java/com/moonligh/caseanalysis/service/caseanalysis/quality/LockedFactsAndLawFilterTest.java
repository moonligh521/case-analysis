package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.List;
import org.junit.jupiter.api.Test;

class LockedFactsAndLawFilterTest {

    @Test
    void lockedFactsMarksWarrantyAsInference() {
        CaseOrganizeSnapshot org = new CaseOrganizeSnapshot();
        org.setFacts(List.of(
                "双方确认到货验收完成",
                "合同约定分四期付款",
                "2023年8月29日质保期届满",
                "催款表载明项目方未支付"));
        LockedFactsView view = LockedFactsView.from(org);
        assertTrue(view.rulesBlock().contains("附条件AI推断") || view.rulesBlock().contains("分四期"));
        assertTrue(view.rules().stream().anyMatch(r -> r.contains("分四期") || r.contains("质保")));
    }

    @Test
    void lawFilterDropsInvalidAndDedups() {
        DocumentPanelItem a = new DocumentPanelItem();
        a.setName("某办法");
        a.setArticleNo("第1条");
        a.setEffectiveness("废止或失效");
        DocumentPanelItem b = new DocumentPanelItem();
        b.setName("某办法");
        b.setArticleNo("第1条");
        b.setEffectiveness("现行有效");
        DocumentPanelItem c = new DocumentPanelItem();
        c.setName("某办法");
        c.setArticleNo("第1条");
        c.setEffectiveness("现行有效");
        List<DocumentPanelItem> out = LawApplyHitFilter.filterStatutes(List.of(a, b, c));
        assertEquals(1, out.size());
        assertEquals("现行有效", out.get(0).getEffectiveness());
    }

    @Test
    void p07FilterRequiresConcreteVerifiedArticle() {
        DocumentPanelItem candidateOnly = new DocumentPanelItem();
        candidateOnly.setName("中华人民共和国民法典");
        candidateOnly.setEffectiveness("现行有效");

        DocumentPanelItem historical = new DocumentPanelItem();
        historical.setName("中华人民共和国合同法");
        historical.setArticleNo("第一百零九条");
        historical.setContent("当事人一方未支付价款或者报酬的，对方可以要求其支付价款或者报酬。");
        historical.setEffectiveness("现行有效");
        historical.setHistoricalCandidate(true);

        DocumentPanelItem verified = new DocumentPanelItem();
        verified.setName("中华人民共和国民法典");
        verified.setArticleNo("第五百七十七条");
        verified.setContent("当事人一方不履行合同义务或者履行合同义务不符合约定的，应当承担继续履行、采取补救措施或者赔偿损失等违约责任。");
        verified.setEffectiveness("现行有效");

        List<DocumentPanelItem> out = LawApplyHitFilter.filterVerifiedStatutes(
                List.of(candidateOnly, historical, verified));
        assertEquals(1, out.size());
        assertEquals("第五百七十七条", out.get(0).getArticleNo());
    }
}
