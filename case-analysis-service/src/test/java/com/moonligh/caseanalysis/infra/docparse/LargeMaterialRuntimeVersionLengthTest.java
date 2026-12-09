package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LargeMaterialRuntimeVersionLengthTest {

    @Test
    void currentFingerprintExceedsLegacyVarchar128AndFitsRuntimeColumn() {
        String fingerprint = LargeMaterialRuntimeService.materialVersion("采购合同.pdf", "确认稿正文");
        assertTrue(
                fingerprint.length() <= LargeMaterialRuntimeRepository.MATERIAL_VERSION_MAX_CHARS,
                () -> "fingerprint len=" + fingerprint.length());
    }

    @Test
    void longPaymentClauseFactKeyIsTypePlusSha256() {
        String quote = "3.3合同项下全部货物交付、安装调试完成并验收合格后，甲方在收到项目方支付的中标合同总价款的97%后，"
                + "乙方向甲方开具相应金额的增值税专用发票后，7个工作日内，甲方向乙方支付本合同总价款的37%，"
                + "计人民币(大写)：伍拾叁万柒仟伍佰叁拾柒元壹角壹分整（小写：¥537,537.11元），并向乙方出具终验报告；"
                + "3.4本合同剩余3%的货款作为质量保证金，质保期十二个月（自竣工验收合格之日算起），"
                + "质保期内无非人为因素且无法解决的质量问题的，甲方根据乙方开具的相应金额的增值税专用发票一次性无息付清，"
                + "计：肆万叁仟伍佰捌拾肆元玖分整（小写：¥43,584.09元）。".repeat(3);
        String key = LargeMaterialRuntimeRepository.digestFactKey("PAYMENT", quote);
        assertTrue(key.matches("PAYMENT:[0-9a-f]{64}"), () -> "fact_key=" + key);
        assertEquals("PAYMENT:".length() + 64, key.length());
        assertTrue(key.length() <= LargeMaterialRuntimeRepository.FACT_KEY_MAX_CHARS, () -> "fact_key len=" + key.length());
    }

    @Test
    void whitespaceDoesNotChangeFactKey() {
        assertEquals(
                LargeMaterialRuntimeRepository.digestFactKey("PAYMENT", "3.1  支付30%"),
                LargeMaterialRuntimeRepository.digestFactKey("PAYMENT", "3.1 支付30%"));
    }

    @Test
    void differentQuotesYieldDifferentFactKeys() {
        assertNotEquals(
                LargeMaterialRuntimeRepository.digestFactKey("PAYMENT", "3.1 支付30%"),
                LargeMaterialRuntimeRepository.digestFactKey("PAYMENT", "3.3 支付37%"));
    }

    @Test
    void alreadyDigestedKeyIsNotHashedAgain() {
        String digested = LargeMaterialRuntimeRepository.digestFactKey("PAYMENT", "3.3 支付37%");
        assertEquals(digested, LargeMaterialRuntimeRepository.digestFactKey("PAYMENT", digested));
    }
}
