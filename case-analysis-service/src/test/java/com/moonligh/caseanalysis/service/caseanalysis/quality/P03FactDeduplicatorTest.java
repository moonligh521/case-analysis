package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class P03FactDeduplicatorTest {

    @Test
    void sameMaterialSameClauseKeepsOneFact() {
        List<String> facts = List.of(
                "[材料:买卖合同.pdf · p.3] 3.2、乙方应在初验合格后30日内支付合同价款30%。",
                "[材料:买卖合同.pdf · p.3] 乙方应在初验合格后30日内支付合同价款30%。");
        List<String> out = P03FactDeduplicator.deduplicate(facts);
        assertEquals(1, out.size());
        assertTrue(out.get(0).contains("3.2"));
    }

    @Test
    void clause34LongVersionWithAccountInfoIsDropped() {
        List<String> facts = List.of(
                "[材料:买卖合同.pdf · p.3] 3.4、剩余3%作为质量保证金，质保期十二个月，期满无质量问题且开票后一次性无息付清。",
                "[材料:买卖合同.pdf · p.3] 3.4、剩余3%作为质量保证金，质保期十二个月，期满无质量问题且开票后一次性无息付清。乙方账户信息：开户行招商银行苏州分行 银行账号5120202");
        List<String> out = P03FactDeduplicator.deduplicate(facts);
        assertEquals(1, out.size());
        assertFalse(out.get(0).contains("开户行"));
    }

    @Test
    void differentClausesAreNotMerged() {
        List<String> facts = List.of(
                "[材料:买卖合同.pdf · p.3] 3.2、初验后支付30%。",
                "[材料:买卖合同.pdf · p.3] 3.3、终验后支付37%。");
        List<String> out = P03FactDeduplicator.deduplicate(facts);
        assertEquals(2, out.size());
    }

    @Test
    void riskAndNormalAcceptanceBothKept() {
        List<String> facts = List.of(
                "[材料:验收单.pdf · p.1] 验收存在整改/关联待核：资料缺失。该材料仅反映关联项目/总包验收，不能单独证明本合同终验合格。",
                "[材料:验收单.pdf · p.2] 2022年8月29日到货验收完成（仅能证明到货/初验，不能单独证明终验）");
        List<String> out = P03FactDeduplicator.deduplicate(facts);
        assertEquals(2, out.size());
        assertTrue(out.stream().anyMatch(f -> f.contains("整改/关联待核")));
        assertTrue(out.stream().anyMatch(f -> f.contains("到货验收")));
    }

    @Test
    void userStatementAndMaterialBothKept() {
        List<String> facts = List.of(
                "[用户陈述] 主张货款1016962.10元",
                "[材料:买卖合同.pdf · p.1] 合同价款435840.90元");
        List<String> out = P03FactDeduplicator.deduplicate(facts);
        assertEquals(2, out.size());
    }

    @Test
    void chromeOnlyAndWeakLabelsAreFiltered() {
        List<String> facts = new ArrayList<>(List.of(
                "【附件：验收单.pdf｜第 1/25 页】",
                "[材料:验收单.pdf · p.1] 验收单位签章：",
                "[材料:验收单.pdf · p.1] 部分设备资料缺失"));
        List<String> out = P03FactDeduplicator.deduplicate(facts);
        assertEquals(1, out.size());
        assertTrue(out.get(0).contains("资料缺失"));
    }

    @Test
    void clauseNumberBeforeChineseCharacterIsRecognized() {
        assertEquals("3.4", P03FactDeduplicator.extractClauseNo("3.4本合同剩余3%作为质量保证金"));
    }

    @Test
    void shortAndAncillaryLongVersionsOfClause34BecomeOneFact() {
        List<String> facts = List.of(
                "[材料:采购合同.pdf · p.3] 3.4本合同剩余3%作为质量保证金，质保期十二个月。",
                "[材料:采购合同.pdf · p.3] 3.4本合同剩余3%作为质量保证金，质保期十二个月。乙方账户信息：开户行招商银行 银行账号5120202");
        List<String> out = P03FactDeduplicator.deduplicate(facts);
        assertEquals(1, out.size());
    }

    @Test
    void retainedClause34DoesNotContainBankOrInvoiceMetadata() {
        List<String> facts = List.of(
                "[材料:采购合同.pdf · p.3] 3.4本合同剩余3%作为质量保证金。",
                "[材料:采购合同.pdf · p.3] 3.4本合同剩余3%作为质量保证金。甲方开票信息：税号123");
        List<String> out = P03FactDeduplicator.deduplicate(facts);
        assertEquals(1, out.size());
        assertFalse(out.get(0).contains("银行账号"));
        assertFalse(out.get(0).contains("甲方开票信息"));
    }

    @Test
    void decimalAmountIsNotRecognizedAsClauseNumber() {
        assertNull(P03FactDeduplicator.extractClauseNo("合同价款435840.90元"));
    }

    @Test
    void mergeKeepsAllPagesFromSameClauseGroup() {
        List<String> facts = List.of(
                "[材料:买卖合同.pdf · p.3] 3.2、乙方应在初验合格后30日内支付合同价款30%。",
                "[材料:买卖合同.pdf · p.4] 3.2、乙方应在初验合格后30日内支付合同价款30%。");
        List<String> out = P03FactDeduplicator.deduplicate(facts);
        assertEquals(1, out.size());
        assertTrue(out.get(0).contains("p.3") || out.get(0).contains("3;4") || out.get(0).contains("p.3;4"));
        assertTrue(out.get(0).contains("4") || out.get(0).contains("p.4"));
    }
}
