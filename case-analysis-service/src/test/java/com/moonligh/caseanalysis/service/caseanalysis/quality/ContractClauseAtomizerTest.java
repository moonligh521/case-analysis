package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import org.junit.jupiter.api.Test;

class ContractClauseAtomizerTest {
    @Test
    void removesBankAccountTailFromPaymentCondition() {
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setConditions("3.4 质保期满且无质量问题后，开票7日内付款。乙方账户信息：开户行XX，银行账号123");
        ContractClauseAtomizer.atomize(phase);
        assertTrue(phase.getConditions().contains("质保期满"));
        assertFalse(phase.getConditions().contains("银行账号"));
    }

    @Test
    void removesOcrSpacedAccountHeadingWithoutLosingWarrantyCondition() {
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setConditions("3.4 剩余3%作为质量保证金，质保期十二个月，期满无质量问题且开票后一次性无息付清。\n乙 方 账 户 信 息：开户行XX");
        ContractClauseAtomizer.atomize(phase);
        assertTrue(phase.getConditions().contains("3%"));
        assertTrue(phase.getConditions().contains("质保期"));
        assertTrue(phase.getConditions().contains("一次性无息付清"));
        assertFalse(phase.getConditions().contains("账户信息"));
        assertFalse(phase.getConditions().contains("开户行"));
    }
}
