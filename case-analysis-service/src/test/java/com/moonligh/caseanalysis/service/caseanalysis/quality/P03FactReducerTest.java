package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

class P03FactReducerTest {

    @Test
    void mergesDuplicateSignAndArrearsFactsAcrossShards() {
        CaseOrganizeSnapshot a = new CaseOrganizeSnapshot();
        a.setFacts(List.of(
                "[材料:采购合同.pdf · p.1] 双方签订采购合同",
                "[用户陈述] 尚欠货款1,016,962.10元"));
        a.setClaims(List.of("请求支付尚欠货款1,016,962.10元及利息"));
        CaseOrganizeSnapshot b = new CaseOrganizeSnapshot();
        b.setFacts(List.of(
                "[材料:采购合同.pdf · p.1] 甲乙双方签订采购合同一份",
                "[用户陈述] 被告尚欠原告货款1016962.10元",
                "[材料:验收单.pdf · p.2] 货物已到货并验收"));
        b.setClaims(List.of("请求判令支付尚欠货款1,016,962.10元及逾期利息"));

        CaseOrganizeSnapshot merged = P03FactReducer.reduce(List.of(a, b));
        assertEquals(1, countMatching(merged.getFacts(), "签订"));
        assertEquals(1, countMatching(merged.getFacts(), "尚欠"));
        assertEquals(1, countMatching(merged.getFacts(), "验收"));
        assertEquals(1, merged.getClaims().size());
    }

    @Test
    void keepsAmountConflictAsPendingCheck() {
        CaseOrganizeSnapshot a = new CaseOrganizeSnapshot();
        a.setFacts(List.of("[材料:催款表.xlsx] 尚欠货款1,016,962.10元"));
        CaseOrganizeSnapshot b = new CaseOrganizeSnapshot();
        b.setFacts(List.of("[材料:催款表.xlsx] 尚欠货款800,000元"));

        CaseOrganizeSnapshot merged = P03FactReducer.reduce(List.of(a, b));
        assertTrue(merged.getPendingChecks().stream().anyMatch(s -> s.contains("CONFLICT") || s.contains("冲突")));
        assertEquals(2, countMatching(merged.getFacts(), "尚欠"));
    }

    @Test
    void doesNotMergeDifferentPaymentPhases() {
        CaseOrganizeSnapshot a = new CaseOrganizeSnapshot();
        a.setClaims(List.of("请求支付3.1条约定的30%进度款435,840.90元"));
        CaseOrganizeSnapshot b = new CaseOrganizeSnapshot();
        b.setClaims(List.of("请求支付3.2条约定的30%进度款435,840.90元"));

        CaseOrganizeSnapshot merged = P03FactReducer.reduce(List.of(a, b));
        assertEquals(2, merged.getClaims().size());
    }

    private static long countMatching(List<String> lines, String token) {
        if (lines == null) {
            return 0;
        }
        return lines.stream().filter(s -> s != null && s.contains(token)).count();
    }
}
