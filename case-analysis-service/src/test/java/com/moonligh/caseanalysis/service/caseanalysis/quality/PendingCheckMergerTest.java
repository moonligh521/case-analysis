package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceAnchor;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.List;
import org.junit.jupiter.api.Test;

class PendingCheckMergerTest {

    @Test
    void mergesSameCheckIdAndCombinesAnchors() {
        EvidenceAnchor a1 = anchor("合同.pdf", 3);
        EvidenceAnchor a2 = anchor("合同.pdf", 5);
        PendingCheck first = PendingCheckFactory.deterministic(
                PendingCheckIds.PROJECT_PAYMENT_97,
                "CONTRACT_PAYMENT",
                "待补项目方支付中标合同总价款97%的凭证",
                "影响第3期付款",
                "test",
                List.of(a1),
                List.of("PHASE_3"));
        PendingCheck second = PendingCheckFactory.deterministic(
                PendingCheckIds.PROJECT_PAYMENT_97,
                "CONTRACT_PAYMENT",
                "待补项目方支付中标合同总价款97%的凭证",
                "影响第3期付款",
                "test2",
                List.of(a2),
                List.of("PHASE_3"));
        List<PendingCheck> merged = PendingCheckMerger.merge(List.of(first), List.of(second));
        assertEquals(1, merged.size());
        assertEquals(2, merged.get(0).getAnchors().size());
    }

    @Test
    void doesNotResetConfirmedStatus() {
        PendingCheck confirmed = PendingCheckFactory.deterministic(
                PendingCheckIds.FINAL_ACCEPTANCE_REPORT,
                "ACCEPTANCE",
                "待补终验",
                "影响终验",
                "test");
        confirmed.setStatus("CONFIRMED");
        PendingCheck pending = PendingCheckFactory.deterministic(
                PendingCheckIds.FINAL_ACCEPTANCE_REPORT,
                "ACCEPTANCE",
                "待补终验",
                "影响终验",
                "test2");
        List<PendingCheck> merged = PendingCheckMerger.merge(List.of(confirmed), List.of(pending));
        assertEquals("CONFIRMED", merged.get(0).getStatus());
    }

    @Test
    void takesHigherPriority() {
        PendingCheck p1 = PendingCheckFactory.deterministic(
                PendingCheckIds.INVOICE_AND_DELIVERY, "INVOICE", "msg", "impact", "test");
        p1.setPriority("P2");
        PendingCheck p0 = PendingCheckFactory.deterministic(
                PendingCheckIds.INVOICE_AND_DELIVERY, "INVOICE", "msg", "impact", "test2");
        p0.setPriority("P0");
        List<PendingCheck> merged = PendingCheckMerger.merge(List.of(p1), List.of(p0));
        assertEquals("P0", merged.get(0).getPriority());
    }

    @Test
    void legacyDisplayIncludesPriorityPrefix() {
        PendingCheck item = PendingCheckFactory.deterministic(
                PendingCheckIds.PAID_AMOUNT_FLOW, "PAYMENT", "待补流水", "影响核销", "test");
        List<String> display = PendingCheckMerger.toLegacyDisplay(List.of(item));
        assertEquals(1, display.size());
        assertTrue(display.get(0).contains("[待补证][P0]"));
        assertTrue(display.get(0).contains("待补流水"));
    }

    private static EvidenceAnchor anchor(String file, int page) {
        EvidenceAnchor anchor = new EvidenceAnchor();
        anchor.setFileName(file);
        anchor.setPageFrom(page);
        anchor.setPageTo(page);
        return anchor;
    }
}
