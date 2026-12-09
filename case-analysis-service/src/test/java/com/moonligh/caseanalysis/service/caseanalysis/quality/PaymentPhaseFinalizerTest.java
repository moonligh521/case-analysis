package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.List;
import org.junit.jupiter.api.Test;

class PaymentPhaseFinalizerTest {

    @Test
    void atomizesAfterReconcileWouldHaveRestoredAccountTail() {
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase("3.4");
        phase.setRatio("3%");
        phase.setAmount("43584.09");
        phase.setSource("采购合同.pdf:p.3-4");
        phase.setStatus("CONFIRMED");
        phase.setConditionStatus("UNPROVEN");
        phase.setConditions("""
                3.4本合同剩余3%的货款作为质量保证金，质保期十二个月（自竣工验收合格之日算起），\
                质保期内无非人为因素且无法解决的质量问题的，甲方根据乙方开具的相应金额的增值税专用发票\
                一次性无息付清，计：肆万叁仟伍佰捌拾肆元玖分整（小写：¥43,584.09元）。\
                乙方账户信息：开户行招商银行苏州分行姑苏支行 银行账号5120202 \
                统一社会信用代码9134815761 单位注册地址安徽省合肥市""");
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setPaymentPhases(List.of(phase));

        PaymentPhaseFinalizer.Result result = PaymentPhaseFinalizer.finalizeSnapshot(snap);

        assertTrue(result.paymentPhaseFinalized());
        assertEquals(1, result.paymentPhaseAncillaryTextRemovedCount());
        String conditions = snap.getPaymentPhases().get(0).getConditions();
        assertTrue(conditions.contains("3%"));
        assertTrue(conditions.contains("质保期"));
        assertTrue(conditions.contains("质量问题"));
        assertTrue(conditions.contains("发票"));
        assertTrue(conditions.contains("一次性无息付清"));
        assertFalse(conditions.contains("账户信息"));
        assertFalse(conditions.contains("开户行"));
        assertFalse(conditions.contains("银行账号"));
        assertFalse(conditions.contains("统一社会信用代码"));
        assertFalse(conditions.contains("单位注册地址"));
        assertEquals("采购合同.pdf:p.3-4", snap.getPaymentPhases().get(0).getSource());
    }

    @Test
    void keepsDistinctPhasesWhenConditionTextIsShortened() {
        ContractPaymentPhase a = phase("3.1", "30%", "签约后付款。乙方账户信息：开户行X");
        ContractPaymentPhase b = phase("3.2", "30%", "初验后付款。乙方账户信息：开户行X");
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setPaymentPhases(List.of(a, b));

        PaymentPhaseFinalizer.finalizeSnapshot(snap);

        assertEquals(2, snap.getPaymentPhases().size());
        assertEquals("3.1", snap.getPaymentPhases().get(0).getPhase());
        assertEquals("3.2", snap.getPaymentPhases().get(1).getPhase());
    }

    private static ContractPaymentPhase phase(String id, String ratio, String conditions) {
        ContractPaymentPhase p = new ContractPaymentPhase();
        p.setPhase(id);
        p.setRatio(ratio);
        p.setConditions(conditions);
        p.setSource("合同.pdf:p.3");
        return p;
    }
}
