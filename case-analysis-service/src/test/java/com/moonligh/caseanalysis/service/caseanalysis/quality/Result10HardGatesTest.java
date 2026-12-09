package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class Result10HardGatesTest {

    @Test
    void titleAndDisclaimerOpinionIsEmptyShell() {
        CaseAnalysisResults.OpinionBlock opinion = new CaseAnalysisResults.OpinionBlock();
        opinion.setTitle("法律意见");
        opinion.setSections(List.of(Map.of("h", "声明", "body", CaseAnalysisResults.AI_DISCLAIMER)));
        assertTrue(MinimumDeliverableGate.isOpinionShell(opinion, null));
    }

    @Test
    void substantialOpinionPassesMinGate() {
        CaseAnalysisResults.OpinionBlock opinion = new CaseAnalysisResults.OpinionBlock();
        opinion.setTitle("法律意见");
        opinion.setSections(List.of(Map.of(
                "body",
                "结论一：货款本金请求部分成立，应支持已成就条件的期次。结论二：利息请求须按逾期期次分段计算，不能把尚未到期的质保金一并计入。"
                        + "合同3.1条约定30%须项目方付款且乙方开票后七个工作日支付，见 fact-31 与采购合同.pdf:p.3。"
                        + "3.2条到货初验后另付30%，不能与3.1条合并。"
                        + "依据《中华人民共和国民法典》第五百二十六条关于先履行抗辩。"
                        + "主要风险在于质保金3.4条条件是否成就。待补银行流水与签章齐全的验收单原件。建议下一步先固定验收证据并按期次起诉。")));
        assertFalse(MinimumDeliverableGate.isOpinionShell(opinion, null));
    }

    @Test
    void dropsCivilCode799ByArticleNoNotName() {
        DocumentPanelItem item = DocumentPanelItem.statute("中华人民共和国民法典", "799", "竣工验收", "");
        List<DocumentPanelItem> out = LawApplyHitFilter.filterStatutesForContract(List.of(item), "买卖合同货款");
        assertTrue(out.isEmpty());
    }

    @Test
    void doesNotDropNationalLawJustBecauseNameContainsShi() {
        DocumentPanelItem item = DocumentPanelItem.statute("中华人民共和国市场主体登记管理条例", "第2条", "登记", "");
        item.setEffectiveness("行政法规");
        List<DocumentPanelItem> out = LawApplyHitFilter.filterStatutesForContract(List.of(item), "买卖合同货款");
        assertEquals(1, out.size());
    }

    @Test
    void citationGateRejectsUnhitStatute() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getLawApply().setStatutes(List.of(Map.of("name", "中华人民共和国民法典", "articleNo", "799")));
        DocumentPanelItem hit = DocumentPanelItem.statute("中华人民共和国民法典", "第526条", "", "");
        CaseGuardResult guard = new CaseGuardResult();
        CitationResolutionService resolutionService = new CitationResolutionService();
        new CitationExactHitGate(resolutionService).enforce(results, List.of(hit), List.of(), guard);
        assertTrue(results.getLawApply().getStatutes().isEmpty());
        assertEquals("BLOCKED", guard.getStatus());
        // CITATION_UNRESOLVED → RETRIEVAL_GAP：阻断展示，禁止自动重跑
        assertTrue(guard.getRerunPlan() == null || guard.getRerunPlan().isEmpty());
        assertTrue(guard.getIssueItems().stream()
                .anyMatch(i -> i != null && "CITATION_UNRESOLVED".equals(i.getCode())));
        assertEquals(
                QualityIssueDisposition.RETRIEVAL_GAP,
                new QualityIssueClassifier().classify(guard.getIssueItems().stream()
                        .filter(i -> "CITATION_UNRESOLVED".equals(i.getCode()))
                        .findFirst()
                        .orElseThrow()));
    }

    @Test
    void citationGateSurvivesNullHitArticleNo() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getLawApply().setStatutes(List.of(Map.of("name", "中华人民共和国民法典", "articleNo", "第526条")));
        DocumentPanelItem hit = DocumentPanelItem.statute("中华人民共和国民法典", null, "", "");
        CaseGuardResult guard = new CaseGuardResult();
        CitationResolutionService resolutionService = new CitationResolutionService();
        new CitationExactHitGate(resolutionService).enforce(results, List.of(hit), List.of(), guard);
        assertTrue(results.getLawApply().getStatutes().isEmpty());
        assertEquals("BLOCKED", guard.getStatus());
    }

    @Test
    void p11BlockBuildsRerunPlan() {
        CaseGuardResult guard = new CaseGuardResult();
        P11GuardStatus.addBlock(guard, "EMPTY_SHELL", "opinion", "opinion", "法律意见为空壳", "重跑意见");
        assertEquals("BLOCKED", guard.getStatus());
        assertFalse(Boolean.TRUE.equals(guard.getPassed()));
        assertEquals("P08", guard.getRerunPlan().get(0).get("node"));
    }
}
