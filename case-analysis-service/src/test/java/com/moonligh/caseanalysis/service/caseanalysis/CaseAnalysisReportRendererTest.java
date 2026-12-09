package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CaseAnalysisReportRendererTest {

    @Test
    void rendersFiveResultSections() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setPlaintiffs(List.of("甲公司"));
        organize.setDefendants(List.of("乙公司"));
        organize.setFacts(List.of("货款未付"));
        organize.setClaims(List.of("支付货款"));

        CaseDisputeItem dispute = new CaseDisputeItem();
        dispute.setTitle("价款是否应当支付");
        dispute.setElaboration("买方未按约付款。");

        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getJudgment().setNote("类案参考，非胜诉概率或法官倾向预测");
        results.getJudgment().setSimilarCases(List.of(Map.of("title", "类案A", "caseNo", "（2023）民初1号")));
        results.getLawApply().getStatutes().add(Map.of("name", "民法典", "articleNo", "第五百七十七条"));
        results.getOpinion().setTitle("法律意见");
        results.getOpinion().setSections(List.of(Map.of("h", "法律分析", "body", "合同成立。")));
        results.getEvidence().setExisting(List.of(Map.of("name", "合同", "purpose", "证明价款")));
        results.getExtend().setItems(List.of(Map.of("question", "能否主张违约金", "answer", "需看约定。")));

        String text = CaseAnalysisReportRenderer.render("买卖货款案", organize, List.of(dispute), results);
        assertTrue(text.contains("法律意见分析"));
        assertTrue(text.contains("裁判预测"));
        assertTrue(text.contains("法律适用"));
        assertTrue(text.contains("法律意见"));
        assertTrue(text.contains("证据清单"));
        assertTrue(text.contains("延展分析"));
        assertTrue(text.contains("民法典"));
        assertTrue(text.contains("能否主张违约金"));
        assertTrue(text.contains("（2023）民初1号"));
    }
}
