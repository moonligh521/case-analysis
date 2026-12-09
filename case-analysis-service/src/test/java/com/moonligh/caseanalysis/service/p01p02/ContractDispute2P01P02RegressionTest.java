package com.moonligh.caseanalysis.service.p01p02;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.KnowledgeStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFactEvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.infra.docparse.LegalFieldType;
import com.moonligh.caseanalysis.infra.docparse.PageRecognizeStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognizedPage;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.CaseKnowledgeProjector;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.FactCompletenessProfiler;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 合同纠纷2口径：缺终验/流水不得让 P01/P02 失分或阻断。 */
class ContractDispute2P01P02RegressionTest {

    @Test
    void blurryContractStillContinuesAndDoesNotProveAcceptance() {
        RecognizedPage page = RecognizedPage.builder()
                .pageNo(1)
                .status(PageRecognizeStatus.SUCCESS)
                .mergedText("甲方：酒泉某商贸有限公司 合同总价人民币1,280,000元 到货验收合格")
                .ocrConfidence(0.48)
                .build();
        MaterialPageQualityEvaluator evaluator = new MaterialPageQualityEvaluator();
        MaterialFieldCandidateExtractor extractor = new MaterialFieldCandidateExtractor();
        MaterialConfirmationService confirm = new MaterialConfirmationService();

        var qualities = evaluator.evaluate("att-c2", List.of(page));
        var fields = extractor.extract("case-c2", "att-c2", "采购合同.pdf", List.of(page));
        confirm.replacePageQualities("att-c2", qualities);
        confirm.replaceCandidates("att-c2", fields);
        var snap = confirm.confirmFile("att-c2", "v1", FileRelevance.RELATED, "lawyer", page.getMergedText());

        assertTrue(snap.canContinue());
        assertTrue(fields.stream().anyMatch(f -> f.getFieldType() == LegalFieldType.AMOUNT));
        assertTrue(fields.stream().anyMatch(f ->
                f.getQuote() != null && f.getQuote().contains("到货验收")));
        assertFalse(snap.factsProven());

        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        CaseFact cf = new CaseFact();
        cf.setCaseFactId("CF-ACCEPT");
        cf.setProposition("到货验收合格");
        cf.setSourceType("MATERIAL");
        cf.setStatus("PENDING_VERIFY");
        CaseFactEvidenceRef ref = new CaseFactEvidenceRef();
        ref.setFileName("采购合同.pdf");
        ref.setPageNo(1);
        ref.setQuote("到货验收合格");
        ref.setRelation("SUPPORT");
        ref.setValidationStatus("PENDING_VERIFY");
        cf.getEvidenceRefs().add(ref);
        organize.setCaseFacts(List.of(cf));

        var graph = new CaseKnowledgeProjector(new FactCompletenessProfiler()).project("case-c2", null, organize);
        assertTrue(graph.getFacts().stream().anyMatch(f ->
                "CF-ACCEPT".equals(f.getCaseFactId())
                        && f.getStatus() == KnowledgeStatus.PENDING_VERIFY
                        && "采购合同.pdf:p.1".equals(f.getSourceLocator())));
        P01P02QualityScorer.ScoreCard card = new P01P02QualityScorer().score(
                P01P02QualityScorer.EvalSample.builder()
                        .fieldF1(0.9)
                        .locatorAccuracy(1.0)
                        .calibrationScore(0.88)
                        .riskF1(0.86)
                        .stateMachineScore(1.0)
                        .highConfidenceErrors(0)
                        .factUpgradeErrors(0)
                        .materialCompleteness(0.35)
                        .build());
        assertTrue(card.passed());
        assertTrue(card.materialCompletenessScore() < 50);
    }
}
