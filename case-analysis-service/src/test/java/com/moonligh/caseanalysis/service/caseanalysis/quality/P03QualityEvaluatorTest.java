package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CriticalDefectCode;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import java.util.List;
import org.junit.jupiter.api.Test;

class P03QualityEvaluatorTest {

    private final P03QualityEvaluator evaluator = new P03QualityEvaluator();

    @Test
    void degradedCapsAt84() {
        NodeQualityContext ctx = NodeQualityContext.builder()
                .nodeCode("P03")
                .degraded(true)
                .plaintiffs(List.of("甲公司"))
                .defendants(List.of("乙公司"))
                .hasBreachFact(true)
                .facts(List.of(NodeQualityContext.OrganizeFactHook.builder()
                        .factType("PAYMENT")
                        .text("已付首期")
                        .sourceIds(List.of("att-1:p2"))
                        .build()))
                .paymentPhases(List.of(phase("1")))
                .build();
        NodeQualityReport r = evaluator.evaluate(ctx);
        assertTrue(r.getScore() <= 84);
        assertFalse(r.passed());
    }

    @Test
    void readyWithRiskCanRunDoesNotRedlineCapIncompleteInvoiceKeys() {
        NodeQualityContext ctx = NodeQualityContext.builder()
                .nodeCode("P03")
                .degraded(false)
                .canRunDownstream(true)
                .factCompleteness("PARTIAL")
                .missingFactKeys(List.of("INVOICE", "ACCEPTANCE", "BANK_FLOW"))
                .plaintiffs(List.of("甲公司"))
                .defendants(List.of("乙公司"))
                .hasBreachFact(true)
                .facts(List.of(NodeQualityContext.OrganizeFactHook.builder()
                        .factType("PAYMENT")
                        .text("合同约定分期付款")
                        .sourceIds(List.of("att-1:p1"))
                        .build()))
                .paymentPhases(List.of(phase("1")))
                .build();
        NodeQualityReport r = evaluator.evaluate(ctx);
        assertTrue(r.getScore() >= 85, "score=" + r.getScore() + " cap=" + r.getScoreCap());
        assertTrue(r.passed());
        assertTrue(r.getScoreCap() == null);
    }

    @Test
    void missingBreachFails() {
        ContractPaymentPhase phase = phase("1");
        NodeQualityContext ctxMissingBreach = NodeQualityContext.builder()
                .nodeCode("P03")
                .degraded(false)
                .plaintiffs(List.of("甲公司"))
                .defendants(List.of("乙公司"))
                .hasBreachFact(false)
                .paymentPhases(List.of(phase))
                .facts(List.of(NodeQualityContext.OrganizeFactHook.builder()
                        .factType("PAYMENT")
                        .text("付款计划已提取")
                        .sourceIds(List.of("att-1:p1"))
                        .build()))
                .pendingChecks(List.of())
                .build();
        NodeQualityReport r = evaluator.evaluate(ctxMissingBreach);
        assertTrue(r.getCriticalDefects().stream()
                .anyMatch(d -> d.getCode() == CriticalDefectCode.FACT_SOURCE_MISSING
                        || "BREACH".equals(d.getFieldPath())));
        assertFalse(r.passed());
    }

    private static ContractPaymentPhase phase(String no) {
        ContractPaymentPhase p = new ContractPaymentPhase();
        p.setPhase(no);
        p.setRatio("30%");
        p.setConditionStatus("UNPROVEN");
        return p;
    }
}
