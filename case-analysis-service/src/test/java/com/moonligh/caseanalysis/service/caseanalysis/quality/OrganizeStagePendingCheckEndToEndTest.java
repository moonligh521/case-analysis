package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PaymentPhaseLedgerTest;
import java.util.List;
import org.junit.jupiter.api.Test;

class OrganizeStagePendingCheckEndToEndTest {

    private final P03EvidenceLedgerCompiler ledgerCompiler = new P03EvidenceLedgerCompiler(
            new ObjectMapper(),
            new ContractScenarioRouter(),
            List.of(
                    new AcceptanceEvidenceExtractor(),
                    new WarrantyEvidenceExtractor(),
                    new GenericContractEvidenceExtractor()));

    private final P03SnapshotComposer snapshotComposer = new P03SnapshotComposer(new ObjectMapper());

    @Test
    void normalModePreservesLedgerPendingChecksThroughGuards() throws Exception {
        assertPendingChecksSurvivePipeline("NORMAL");
    }

    @Test
    void cacheHitModePreservesLedgerPendingChecksThroughGuards() throws Exception {
        assertPendingChecksSurvivePipeline("CACHE_HIT");
    }

    @Test
    void degradedModePreservesLedgerPendingChecksThroughGuards() throws Exception {
        assertPendingChecksSurvivePipeline("DEGRADED_EVIDENCE_GAP");
    }

    private void assertPendingChecksSurvivePipeline(String mode) throws Exception {
        CaseSyncSnapshot sync = PaymentPhaseLedgerTest.pageFactsSync();
        P03EvidenceLedger ledger = ledgerCompiler.compile(sync);

        CaseOrganizeSnapshot narrative = new CaseOrganizeSnapshot();
        narrative.setPlaintiffs(List.of("甲公司"));
        narrative.setDefendants(List.of("乙公司"));
        narrative.setCauseOfAction("买卖合同纠纷");
        narrative.setFacts(List.of(
                "[用户陈述] 2022年签订采购合同",
                "[材料:采购合同.pdf · p.3] 合同第3.3条约定项目方支付97%后支付37%货款"));
        narrative.setClaims(List.of("请求支付货款"));

        CaseOrganizeSnapshot snap = snapshotComposer.compose(sync, ledger, narrative);
        snap.setOrganizeMode(mode);

        OrganizeFactSeedGuard.apply(snap);
        OrganizeOutputGuard.apply(snap);
        PendingCheckInvariant.enforce(ledger, snap);
        PendingCheckMerger.normalizeSnapshot(snap);

        assertTrue(snap.getPendingCheckItems().stream()
                .anyMatch(p -> PendingCheckIds.PROJECT_PAYMENT_97.equals(p.getCheckId())));
        assertTrue(snap.getPendingCheckItems().stream()
                .anyMatch(p -> PendingCheckIds.FINAL_ACCEPTANCE_REPORT.equals(p.getCheckId())
                        || PendingCheckIds.ACCEPTANCE_MATERIAL_RELATION.equals(p.getCheckId())));
        assertTrue(snap.getPendingCheckItems().stream()
                .anyMatch(p -> PendingCheckIds.INVOICE_AND_DELIVERY.equals(p.getCheckId())));
        assertTrue(snap.getPendingCheckItems().stream()
                .anyMatch(p -> PendingCheckIds.PAID_AMOUNT_FLOW.equals(p.getCheckId())));
        assertFalse(snap.getPendingChecks().isEmpty());
        assertFalse(snap.getFacts().stream().anyMatch(f -> f.contains("资料缺失 2、")));
    }

    @Test
    void denoisesAiDuplicatesAndDemotesSuggestedClaims() {
        CaseSyncSnapshot sync = PaymentPhaseLedgerTest.pageFactsSync();
        sync.setSummary("原告请求被告支付欠付合同货款");
        P03EvidenceLedger ledger = ledgerCompiler.compile(sync);

        CaseOrganizeSnapshot narrative = new CaseOrganizeSnapshot();
        narrative.setPlaintiffs(List.of("甲公司"));
        narrative.setDefendants(List.of("乙公司"));
        narrative.setCauseOfAction("买卖合同纠纷");
        narrative.setFacts(List.of("[用户陈述] 请求支付欠款"));
        narrative.setClaims(List.of(
                "请求支付欠付合同款",
                "主张逾期付款利息/资金占用损失",
                "诉讼费由被告承担"));
        narrative.setPendingChecks(List.of(
                "项目方是否支付97%回款",
                "终验报告是否齐全",
                "发票开具送达签收",
                "整改完成情况",
                "已付款流水与核销",
                "总包验收与本合同关联",
                "管辖法院约定与用户选择是否一致，需核对争议解决条款页码",
                "合同印章真伪鉴定材料是否齐全"));

        CaseOrganizeSnapshot snap = snapshotComposer.compose(sync, ledger, narrative);
        OrganizeOutputGuard.apply(snap);
        PendingCheckLimiter.limitForDisplayAndDownstream(snap);
        PendingCheckMerger.normalizeSnapshot(snap);

        long pendingCount = snap.getPendingCheckItems().stream()
                .filter(p -> "PENDING".equals(p.getStatus()) || p.getStatus() == null)
                .count();
        long aiCount = snap.getPendingCheckItems().stream()
                .filter(p -> "AI_CANDIDATE".equals(p.getKind()))
                .count();
        assertTrue(pendingCount <= 10);
        assertTrue(aiCount <= 2);
        assertTrue(snap.getPendingCheckItems().stream()
                .anyMatch(p -> PendingCheckIds.PROJECT_PAYMENT_97.equals(p.getCheckId())));
        assertTrue(snap.getPendingCheckItems().stream()
                .anyMatch(p -> PendingCheckIds.FINAL_ACCEPTANCE_REPORT.equals(p.getCheckId())));
        assertTrue(snap.getClaims().stream().anyMatch(c -> c.contains("欠付合同款")));
        assertTrue(snap.getClaims().stream().noneMatch(c -> c.contains("利息") || c.contains("诉讼费")));
        assertTrue(snap.getSuggestedClaims().stream().anyMatch(s -> s.getText().contains("利息")));
    }
}
