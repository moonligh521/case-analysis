package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

class OrganizeOutputGuardTest {

    @Test
    void dropsTagOnlyAndDivertsAiFacts() {
        OrganizeOutputGuard.DivertedFacts out = OrganizeOutputGuard.divertUnanchoredFacts(
                List.of("[文件]", "[AI分析] 可能已过诉讼时效", "[材料:合同.pdf] 合同签订于2022年"));
        assertEquals(1, out.facts().size());
        assertTrue(out.facts().get(0).contains("合同签订"));
        assertTrue(out.aiPendingCandidates().stream().anyMatch(p -> p.getMessage().contains("诉讼时效")));
    }

    @Test
    void rejectsEmptyOrganize() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setPlaintiffs(List.of("甲公司"));
        snap.setCauseOfAction("买卖合同纠纷");
        snap.setFacts(List.of("[文件]"));
        snap.setClaims(List.of("支付货款"));
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> OrganizeOutputGuard.apply(snap));
        assertTrue(ex.getMessage().contains("内容生成失败"));
    }

    @Test
    void acceptsValidOrganize() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setPlaintiffs(List.of("甲公司"));
        snap.setDefendants(List.of("乙公司"));
        snap.setCauseOfAction("买卖合同纠纷");
        snap.setFacts(List.of("[用户陈述] 2022年签订采购合同", "[材料:验收单.pdf] 验收合格"));
        snap.setClaims(List.of("请求支付货款"));
        OrganizeOutputGuard.apply(snap);
        assertEquals(2, snap.getFacts().size());
        assertTrue(snap.getFacts().get(0).startsWith("[用户陈述]") || snap.getFacts().get(0).startsWith("[材料:"));
    }

    @Test
    void allowsPreLitigationCaseWithoutFormalClaimsButMarksGap() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setPlaintiffs(List.of("甲"));
        snap.setDefendants(List.of("乙"));
        snap.setCauseOfAction("机动车交通事故责任纠纷");
        snap.setFacts(List.of("[用户陈述] 甲称乙驾驶车辆发生碰撞，已产生医疗费用"));
        OrganizeOutputGuard.apply(snap);
        assertTrue(snap.getFacts().get(0).startsWith("[用户陈述]"));
        assertTrue(snap.getClaims().isEmpty());
        assertTrue(snap.getPendingChecks() == null || snap.getPendingChecks().isEmpty());
        assertTrue(snap.getGaps().stream().anyMatch(x -> "诉讼请求".equals(x.get("item"))));
    }

    @Test
    void allowsDegradedOrganizeWithoutPartiesButMarksGap() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setOrganizeMode("DEGRADED_EVIDENCE_GAP");
        snap.setCauseOfAction("合同纠纷（待律师确认具体案由）");
        snap.setFacts(List.of("[用户陈述] 2022年签订采购合同，对方拖欠货款"));
        OrganizeOutputGuard.apply(snap);
        assertTrue(snap.getGaps().stream().anyMatch(g -> "当事人".equals(g.get("item"))));
    }

    @Test
    void outputGuardPreservesLedgerDeterministicPendingChecks() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setPlaintiffs(List.of("甲公司"));
        snap.setDefendants(List.of("乙公司"));
        snap.setCauseOfAction("买卖合同纠纷");
        snap.setFacts(List.of(
                "[用户陈述] 2022年签订采购合同",
                "[材料:验收单.pdf] 验收存在整改/关联待核：资料缺失"));
        snap.setClaims(List.of("请求支付货款"));
        snap.setPendingCheckItems(List.of(
                PendingCheckFactory.deterministic(
                        PendingCheckIds.PROJECT_PAYMENT_97,
                        "CONTRACT_PAYMENT",
                        "待补：项目方实际回款凭证（用于核验付款条件是否成就）",
                        "影响付款条件",
                        "ledger"),
                PendingCheckFactory.deterministic(
                        PendingCheckIds.ACCEPTANCE_MATERIAL_RELATION,
                        "QUALITY",
                        "待核：验收材料记载整改事项，需补整改完成、复验及本合同终验材料",
                        "影响终验",
                        "ledger")));
        OrganizeOutputGuard.apply(snap);
        assertTrue(snap.getPendingCheckItems().stream()
                .anyMatch(p -> PendingCheckIds.PROJECT_PAYMENT_97.equals(p.getCheckId())));
        assertTrue(snap.getPendingCheckItems().stream()
                .anyMatch(p -> PendingCheckIds.ACCEPTANCE_MATERIAL_RELATION.equals(p.getCheckId())));
        assertEquals(2, snap.getFacts().size());
    }
}
