package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DisputeCoverageGuardTest {

    private final DisputeCoverageGuard guard = new DisputeCoverageGuard();

    @Test
    void supplementsFromAnalysisFocusWhenLegalLayerThin() {
        List<CaseDisputeItem> disputes = new ArrayList<>();
        CaseDisputeItem gap = new CaseDisputeItem();
        gap.setId("1");
        gap.setTitle("转账截图收款方显示下划线待核实");
        disputes.add(gap);

        List<CaseDisputeItem> out = guard.ensureLegalCoverage(
                disputes, "借款事实与欠条效力；逾期未还的清偿责任");
        assertTrue(out.size() >= 2);
        assertTrue(out.stream().anyMatch(d -> DisputeCoverageGuard.isLegalFocus(d.getTitle())));
    }

    @Test
    void keepsWhenAlreadyHasLegalFoci() {
        List<CaseDisputeItem> disputes = new ArrayList<>();
        CaseDisputeItem a = new CaseDisputeItem();
        a.setTitle("借款合同是否成立");
        CaseDisputeItem b = new CaseDisputeItem();
        b.setTitle("逾期清偿责任范围");
        disputes.add(a);
        disputes.add(b);
        List<CaseDisputeItem> out = guard.ensureLegalCoverage(disputes, "随便");
        // 已有 2 条诉争焦点时，空/弱重点仍可按最少 3 条从种子补齐
        assertTrue(out.size() >= 2);
    }

    @Test
    void padsToMinThreeWhenAnalysisFocusEmpty() {
        List<CaseDisputeItem> disputes = new ArrayList<>();
        CaseDisputeItem only = new CaseDisputeItem();
        only.setTitle("合同款支付条件是否成就？");
        disputes.add(only);
        List<CaseDisputeItem> out = guard.ensureLegalCoverage(
                disputes,
                null,
                List.of("F01 付款节点", "F02 验收瑕疵", "F03 质保金期限"));
        assertTrue(out.size() >= 3);
    }
}
