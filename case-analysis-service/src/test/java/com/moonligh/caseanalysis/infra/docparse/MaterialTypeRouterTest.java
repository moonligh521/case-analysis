package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class MaterialTypeRouterTest {

    @Test
    void classifiesPurchaseContract() {
        assertEquals(
                MaterialTypeRouter.MaterialType.CONTRACT,
                MaterialTypeRouter.classify("采购合同.pdf", "科普展品采购项目采购合同书 甲方 乙方"));
    }

    @Test
    void classifiesAcceptance() {
        assertEquals(
                MaterialTypeRouter.MaterialType.ACCEPTANCE,
                MaterialTypeRouter.classify("验收单.pdf", "到货验收完成"));
    }

    @Test
    void caseIntroWithContractAndAcceptanceNarrativeIsContract() {
        String text = "签订《科普展品采购项目采购合同书》，双方确认货物到货验收完成。质保期为竣工验收合格之日后12个月。";
        assertEquals(
                MaterialTypeRouter.MaterialType.CONTRACT,
                MaterialTypeRouter.classify("01案情介绍.txt", text));
    }
}
