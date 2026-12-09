package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DisputeQualityGateTest {

    @Test
    void padsToMinThreeFromFactSeedsWhenOnlyOneBroadTitle() {
        List<CaseDisputeItem> in = new ArrayList<>();
        CaseDisputeItem only = new CaseDisputeItem();
        only.setId("d1");
        only.setTitle("合同款支付条件是否成就？");
        only.setFactBasis("F01");
        only.setRetrievalQuery("合同款支付条件");
        in.add(only);

        List<String> seeds = List.of(
                "F01 合同约定四期付款及验收后支付",
                "F02 到货验收存在资料与培训瑕疵",
                "F03 质保金对应期限为12个月",
                "F04 被告以项目方未付款抗辩");

        DisputeQualityGate.Result result = DisputeQualityGate.enforce(in, seeds);
        assertTrue(result.needsRetry());
        assertTrue(DisputeQualityGate.isOverlyBroadTitle(only.getTitle()));

        List<CaseDisputeItem> padded = DisputeQualityGate.padFromSeeds(in, seeds);
        assertTrue(padded.size() >= 3);
        assertFalse(padded.stream().allMatch(d -> DisputeQualityGate.isOverlyBroadTitle(d.getTitle())));
    }

    @Test
    void keepsAdequateSpecificDisputes() {
        List<CaseDisputeItem> in = new ArrayList<>();
        in.add(item("d1", "到货验收是否完成并触发二期款？"));
        in.add(item("d2", "验收瑕疵是否足以阻却付款？"));
        in.add(item("d3", "项目方未付款抗辩能否成立？"));

        DisputeQualityGate.Result result = DisputeQualityGate.enforce(in, List.of());
        assertFalse(result.needsRetry());
        assertEquals(3, result.disputes().size());
    }

    @Test
    void structuralRefineDropsDerivativeAndAddsDefense() {
        List<CaseDisputeItem> in = new ArrayList<>();
        in.add(item("d1", "到货验收能否作为质保起算依据？"));
        in.add(item("d2", "质保期届满对付款的影响？"));
        in.add(item("d3", "合同价款支付条件是否成就？"));

        List<String> seeds = List.of(
                "F01 到货验收合格",
                "F02 催款表记载欠款原因项目方未支付",
                "F03 质保期约定竣工验收后12个月");

        List<CaseDisputeItem> refined = DisputeQualityGate.structuralRefine(in, seeds);
        assertTrue(refined.size() >= 3);
        assertTrue(refined.stream().noneMatch(d -> DisputeQualityGate.isDerivativeTitle(d.getTitle())));
        assertTrue(refined.stream().anyMatch(d -> d.getTitle() != null && d.getTitle().contains("抗辩")));
    }

    @Test
    void detectsDerivativeTitles() {
        assertTrue(DisputeQualityGate.isDerivativeTitle("质保期届满对付款的影响？"));
        assertFalse(DisputeQualityGate.isDerivativeTitle("质保期是否已届满？"));
    }

    private static CaseDisputeItem item(String id, String title) {
        CaseDisputeItem d = new CaseDisputeItem();
        d.setId(id);
        d.setTitle(title);
        d.setFactBasis("F01");
        d.setRetrievalQuery(title);
        return d;
    }
}
