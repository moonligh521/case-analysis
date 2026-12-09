package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.AdmissionStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.EvidenceAvailability;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.FactClosureState;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeQualityStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactClosure;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.P03AdmissionDecision;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.InMemoryCaseAnalysisQualityReportRepository;
import java.util.List;
import org.junit.jupiter.api.Test;

class Result56AdmissionAndQualityTest {

    @Test
    void rawScorePreservedWhenRedlineCaps() {
        P03QualityEvaluator evaluator = new P03QualityEvaluator();
        var ctx = com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext.builder()
                .nodeCode("P03")
                .degraded(false)
                .factCompleteness("PARTIAL")
                .missingFactKeys(List.of("BREACH"))
                .plaintiffs(List.of("甲公司"))
                .defendants(List.of("乙公司"))
                .hasBreachFact(true)
                .facts(List.of(com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext.OrganizeFactHook
                        .builder()
                        .factType("PAYMENT")
                        .text("已付")
                        .sourceIds(List.of("a1"))
                        .build()))
                .paymentPhases(List.of())
                .build();
        NodeQualityReport r = evaluator.evaluate(ctx);
        assertNotNull(r.getRawScore());
        assertEquals(84, r.getScoreCap().intValue());
        assertTrue(r.getRawScore() >= r.getScore());
        assertEquals("FAILED_REDLINE", r.getQualityDisposition());
        assertEquals("DIAGNOSTIC", r.getEvaluationKind());
        assertFalse(r.passed());
    }

    @Test
    void priceAndPerformanceMissingBlocksContractProfile() {
        P03AdmissionDecider decider = new P03AdmissionDecider();
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setCauseOfAction("买卖合同纠纷");
        List<FactClosure> closures = List.of(
                closure("PARTY", FactClosureState.PROVEN, EvidenceAvailability.PRESENT_AND_EXTRACTED, "PROVEN"),
                closure("PRICE", FactClosureState.MISSING, EvidenceAvailability.MATERIAL_NOT_PROVIDED, "PROVEN"),
                closure("PAYMENT_PLAN", FactClosureState.PROVEN, EvidenceAvailability.PRESENT_AND_EXTRACTED, "PROVEN"),
                closure("PERFORMANCE", FactClosureState.MISSING, EvidenceAvailability.MATERIAL_NOT_PROVIDED, "PROVEN"),
                closure("BREACH", FactClosureState.CLAIMED, EvidenceAvailability.PRESENT_AND_EXTRACTED, "CLAIMED"));
        P03AdmissionDecision d = decider.decide(snap, new CaseAnalysisSessionDocument(), closures);
        assertEquals(AdmissionStatus.READY_WITH_RISK, d.getStatus());
        assertTrue(d.isCanRunFullPipeline());
        assertEquals("FULL_DELIVERY", d.getPipelineMode());
        assertTrue(d.getBlockers().stream().anyMatch(b -> "PRICE".equals(b.getFactKey())));
        assertTrue(d.getBlockers().stream().anyMatch(b -> "PERFORMANCE".equals(b.getFactKey())));
    }

    @Test
    void presentButNotExtractedRecommendsReextract() {
        P03AdmissionDecider decider = new P03AdmissionDecider();
        List<FactClosure> closures = List.of(
                FactClosure.builder()
                        .factKey("BREACH")
                        .state(FactClosureState.TO_BE_VERIFIED)
                        .requiredForAdmission(true)
                        .minAcceptableState("CLAIMED")
                        .availability(EvidenceAvailability.PRESENT_BUT_NOT_EXTRACTED)
                        .blockingReason("催款材料已出现但未抽取")
                        .build());
        P03AdmissionDecision d = decider.decide(new CaseOrganizeSnapshot(), new CaseAnalysisSessionDocument(), closures);
        assertEquals("FACT_NOT_EXTRACTED", d.getPrimaryBlocker().getCode());
        assertEquals("REEXTRACT_OR_ANNOTATE", d.getPrimaryBlocker().getRecommendedAction());
    }

    @Test
    void notRunNodesHaveNullScoreSemantics() {
        NodeQualityReport r = NodeQualityReports.notEvaluated("P06", "P03 admission not ready");
        assertEquals(NodeQualityStatus.NOT_APPLICABLE, r.getStatus());
        assertEquals("NOT_EVALUATED", r.getQualityDisposition());
        assertNull(r.getRawScore());
        assertNull(r.getScoreCap());
        assertFalse(r.passed());
        assertFalse(PublishEligibilityPolicy.allRequiredFinalPassed(List.of(r)));
    }

    @Test
    void diagnosticReconcileDoesNotFabricate84ForDownstream() {
        InMemoryCaseAnalysisQualityReportRepository repo = new InMemoryCaseAnalysisQualityReportRepository();
        FinalNodeQualityReconciler reconciler = new FinalNodeQualityReconciler(repo, new RepairTargetResolver());
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setPipelineMode("EVIDENCE_DIAGNOSTIC");
        doc.setTerminalStatus("EVIDENCE_REQUIRED");
        var finals = reconciler.reconcile(doc, new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult(), "run-d");
        NodeQualityReport p06 = finals.stream().filter(x -> "P06".equals(x.getNodeCode())).findFirst().orElseThrow();
        assertEquals("NOT_EVALUATED", p06.getQualityDisposition());
        assertTrue(p06.getScore() == 0);
        assertFalse(p06.passed());
    }

    private static FactClosure closure(
            String key, FactClosureState state, EvidenceAvailability avail, String min) {
        return FactClosure.builder()
                .factKey(key)
                .state(state)
                .requiredForAdmission(true)
                .availability(avail)
                .minAcceptableState(min)
                .blockingReason(state == FactClosureState.MISSING ? key + " missing" : null)
                .build();
    }
}
