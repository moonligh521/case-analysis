package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisProposition;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.List;
import org.junit.jupiter.api.Test;

class P03SnapshotComposerTest {

    private final P03SnapshotComposer composer = new P03SnapshotComposer(new ObjectMapper());

    @Test
    void deepCopyPreservesCanonicalLedgers() {
        CaseOrganizeSnapshot narrative = new CaseOrganizeSnapshot();
        AnalysisProposition proposition = new AnalysisProposition();
        proposition.setPropositionId("P-1");
        AnalysisElement element = new AnalysisElement();
        element.setElementId("E-1");
        element.setSupportStatus(SupportStatus.UNKNOWN);
        narrative.setPropositions(List.of(proposition));
        narrative.setElements(List.of(element));

        CaseOrganizeSnapshot out = composer.compose(
                new CaseSyncSnapshot(),
                new P03EvidenceLedger(List.of(), List.of(), List.of(), "h", java.util.Set.of()),
                narrative);

        assertEquals("P-1", out.getPropositions().get(0).getPropositionId());
        assertEquals("E-1", out.getElements().get(0).getElementId());
    }

    @Test
    void paymentPhasesOnlyFromLedger() {
        CaseSyncSnapshot sync = PaymentPhaseLedgerTest.pageFactsSync();
        P03EvidenceLedger ledger = new P03EvidenceLedger(
                PaymentPhaseLedger.from(sync).phases(), List.of(), List.of(), "h", java.util.Set.of());
        CaseOrganizeSnapshot narrative = new CaseOrganizeSnapshot();
        ContractPaymentPhase wrong = new ContractPaymentPhase();
        wrong.setPhase("9.9");
        narrative.setPaymentPhases(List.of(wrong));
        narrative.setFacts(List.of("模型事实"));
        CaseOrganizeSnapshot out = composer.compose(sync, ledger, narrative);
        assertEquals(4, out.getPaymentPhases().size());
        assertEquals("3.1", out.getPaymentPhases().get(0).getPhase());
    }

    @Test
    void preservesRiskFactsFromLedger() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("用户主张");
        EvidenceFact risk = new EvidenceFact("ACCEPTANCE", "验收存在整改/关联待核：资料缺失", "验收单", "a1", 2, "RISK");
        P03EvidenceLedger ledger = new P03EvidenceLedger(List.of(), List.of(risk), List.of(), "h", java.util.Set.of());
        CaseOrganizeSnapshot narrative = new CaseOrganizeSnapshot();
        narrative.setFacts(List.of("合同已终验合格"));
        CaseOrganizeSnapshot out = composer.compose(sync, ledger, narrative);
        assertTrue(out.getFacts().stream().anyMatch(f -> f.contains("验收存在整改/关联待核")));
        assertFalse(out.getFacts().stream().anyMatch(f -> f.contains("合同已终验合格")));
    }

    @Test
    void keepsDoubtfulFinalAcceptanceStatementInPending() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        P03EvidenceLedger ledger = new P03EvidenceLedger(List.of(), List.of(), List.of(), "h", java.util.Set.of());
        CaseOrganizeSnapshot narrative = new CaseOrganizeSnapshot();
        narrative.setFacts(List.of("尚无终验合格证明，需补充竣工验收材料"));
        CaseOrganizeSnapshot out = composer.compose(sync, ledger, narrative);
        assertFalse(out.getFacts().stream().anyMatch(f -> f.contains("尚无终验合格证明")));
        assertTrue(out.getPendingChecks().stream().anyMatch(f -> f.contains("尚无终验合格证明")));
    }

    @Test
    void blocksUnsourcedAffirmativeFinalAcceptance() {
        assertTrue(P03SnapshotComposer.isUnsourcedAffirmativeFinalAcceptance("合同已终验合格"));
        assertFalse(P03SnapshotComposer.isUnsourcedAffirmativeFinalAcceptance("尚无终验合格证明"));
        assertFalse(P03SnapshotComposer.isUnsourcedAffirmativeFinalAcceptance("[材料:验收单] 终验合格"));
    }

    @Test
    void dropsAttachmentChromeFromNarrativeFacts() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        P03EvidenceLedger ledger = new P03EvidenceLedger(List.of(), List.of(), List.of(), "h", java.util.Set.of());
        CaseOrganizeSnapshot narrative = new CaseOrganizeSnapshot();
        narrative.setFacts(List.of("【附件：验收单.pdf｜第 11/25 页】"));
        CaseOrganizeSnapshot out = composer.compose(sync, ledger, narrative);
        assertFalse(out.getFacts().stream().anyMatch(f -> f.contains("【附件：")));
    }

    @Test
    void modelFilePrefixIsDowngradedToAiPending() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        P03EvidenceLedger ledger = new P03EvidenceLedger(List.of(), List.of(), List.of(), "h", java.util.Set.of());
        CaseOrganizeSnapshot narrative = new CaseOrganizeSnapshot();
        narrative.setFacts(List.of("[文件] 设备已交付"));
        CaseOrganizeSnapshot out = composer.compose(sync, ledger, narrative);
        assertFalse(out.getFacts().stream().anyMatch(f -> f.startsWith("[文件]")));
        assertFalse(out.getFacts().stream().anyMatch(f -> f.contains("[AI归纳，待核]")));
        assertTrue(out.getPendingChecks().stream().anyMatch(f -> f.contains("[AI归纳，待核]")));
    }

    @Test
    void modelCandidateMovesToPendingAndNeverAppearsInFacts() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        P03EvidenceLedger ledger = new P03EvidenceLedger(List.of(), List.of(), List.of(), "h", java.util.Set.of());
        CaseOrganizeSnapshot narrative = new CaseOrganizeSnapshot();
        narrative.setFacts(List.of("被告可能已部分付款，需核对流水"));
        CaseOrganizeSnapshot out = composer.compose(sync, ledger, narrative);
        assertFalse(out.getFacts().stream().anyMatch(x -> x.contains("[AI归纳，待核]")));
        assertTrue(out.getPendingChecks().stream().anyMatch(x -> x.contains("[AI归纳，待核]")));
    }

    @Test
    void duplicateContractTermsAreCollapsedAfterMerge() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        EvidenceFact clause32 = new EvidenceFact(
                "CONTRACT", "3.2、乙方应在初验合格后30日内支付合同价款30%。", "买卖合同.pdf", "f1", 3, "CONFIRMED");
        EvidenceFact clause32Dup = new EvidenceFact(
                "CONTRACT", "乙方应在初验合格后30日内支付合同价款30%。", "买卖合同.pdf", "f2", 3, "CONFIRMED");
        P03EvidenceLedger ledger = new P03EvidenceLedger(List.of(), List.of(clause32, clause32Dup), List.of(), "h", java.util.Set.of());
        CaseOrganizeSnapshot out = composer.compose(sync, ledger, new CaseOrganizeSnapshot());
        long count32 = out.getFacts().stream().filter(f -> f.contains("3.2") || f.contains("初验合格后30日")).count();
        assertEquals(1, count32);
    }

    @Test
    void weakAcceptanceLabelsDoNotAppearInFinalFacts() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        EvidenceFact weak = new EvidenceFact("ACCEPTANCE", "验收单位签章：", "验收单.pdf", "w1", 1, "CONFIRMED");
        EvidenceFact real = new EvidenceFact("ACCEPTANCE", "部分设备资料缺失", "验收单.pdf", "r1", 1, "CONFIRMED");
        P03EvidenceLedger ledger = new P03EvidenceLedger(List.of(), List.of(weak, real), List.of(), "h", java.util.Set.of());
        CaseOrganizeSnapshot out = composer.compose(sync, ledger, new CaseOrganizeSnapshot());
        assertFalse(out.getFacts().stream().anyMatch(f -> f.contains("验收单位签章")));
        assertTrue(out.getFacts().stream().anyMatch(f -> f.contains("资料缺失")));
    }

    @Test
    void modelForgedMaterialPrefixIsNotTrusted() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        EvidenceFact real = new EvidenceFact("CONTRACT", "合同价款435840.90元", "买卖合同.pdf", "f1", 3, "CONFIRMED");
        P03EvidenceLedger ledger = new P03EvidenceLedger(List.of(), List.of(real), List.of(), "h", java.util.Set.of());
        CaseOrganizeSnapshot narrative = new CaseOrganizeSnapshot();
        narrative.setFacts(List.of("[材料:伪造材料 · p.99] 终验合格"));
        CaseOrganizeSnapshot out = composer.compose(sync, ledger, narrative);
        assertFalse(out.getFacts().stream().anyMatch(f -> f.contains("伪造材料")));
        assertFalse(out.getFacts().stream().anyMatch(f -> f.contains("终验合格") && !f.contains("[材料:买卖合同.pdf")));
    }

    @Test
    void riskLedgerFactSurvivesContradictoryModelAcceptanceConclusion() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        EvidenceFact risk = new EvidenceFact(
                "ACCEPTANCE",
                "验收存在整改/关联待核：资料缺失；培训未进行。该材料仅反映关联项目/总包验收，不能单独证明本合同终验合格；需核对与本合同的关联、整改完成情况及终验材料。",
                "验收单.pdf",
                "r1",
                1,
                "RISK");
        P03EvidenceLedger ledger = new P03EvidenceLedger(List.of(), List.of(risk), List.of(), "h", java.util.Set.of());
        CaseOrganizeSnapshot narrative = new CaseOrganizeSnapshot();
        narrative.setFacts(List.of("验收合格，履行完毕", "项目验收已完成"));
        CaseOrganizeSnapshot out = composer.compose(sync, ledger, narrative);
        assertTrue(out.getFacts().stream().anyMatch(f -> f.contains("验收存在整改/关联待核")));
        assertFalse(out.getFacts().stream().anyMatch(f -> f.contains("验收合格，履行完毕")));
    }

    @Test
    void finalFactsContainNoChromeOnlyText() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        EvidenceFact risk = new EvidenceFact("ACCEPTANCE", "验收存在整改/关联待核：资料缺失", "验收单", "a1", 1, "RISK");
        P03EvidenceLedger ledger = new P03EvidenceLedger(List.of(), List.of(risk), List.of(), "h", java.util.Set.of());
        CaseOrganizeSnapshot narrative = new CaseOrganizeSnapshot();
        narrative.setFacts(List.of(
                "【附件：验收单.pdf｜第 1/25 页】",
                "【附件：验收单.pdf｜第 2/25 页】部分设备资料缺失"));
        CaseOrganizeSnapshot out = composer.compose(sync, ledger, narrative);
        assertFalse(out.getFacts().stream().anyMatch(P03FactTextPolicy::isAttachmentChromeOnly));
    }

    @Test
    void suppressesSummaryRestatementAndMetadataCandidates() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("2022年7月11日双方签订采购合同，合同总价1452803元，分四期付款，对方尚欠1016962.1元。");
        sync.setCourt("北京市海淀区人民法院");
        sync.setJudge("张强");
        PendingCheck payment = PendingCheckFactory.deterministic(
                PendingCheckIds.PROJECT_PAYMENT_97, "CONTRACT", "待补：项目方支付97%凭证", "impact", "test");
        PendingCheck acceptance = PendingCheckFactory.deterministic(
                PendingCheckIds.FINAL_ACCEPTANCE_REPORT, "CONTRACT", "待补：终验报告", "impact", "test");
        P03EvidenceLedger ledger = new P03EvidenceLedger(
                List.of(), List.of(), List.of(payment, acceptance), "h", java.util.Set.of());
        CaseOrganizeSnapshot narrative = new CaseOrganizeSnapshot();
        narrative.setFacts(List.of(
                "用户确认双方签订采购合同、合同总价1452803元并分四期付款",
                "法院填写为北京市海淀区人民法院、法官填写为张强",
                "设备运行后出现未记载结构性缺陷需鉴定"));
        narrative.setClaims(List.of("[用户陈述] 请求支付欠款1016962.1元"));
        CaseOrganizeSnapshot out = composer.compose(sync, ledger, narrative);
        assertFalse(out.getPendingChecks().stream().anyMatch(x -> x.contains("用户确认双方签订")));
        assertFalse(out.getPendingChecks().stream().anyMatch(x -> x.contains("法院填写")));
        assertFalse(out.getPendingCheckItems().stream().anyMatch(p ->
                p.getMessage() != null && (p.getMessage().contains("法院填写") || p.getMessage().contains("用户确认双方签订"))));
        assertTrue(out.getPendingChecks().stream().anyMatch(x -> x.contains("结构性缺陷") || x.contains("鉴定"))
                || out.getPendingCheckItems().stream().anyMatch(p ->
                        p.getMessage() != null && (p.getMessage().contains("缺陷") || p.getMessage().contains("鉴定"))));
        assertEquals(1, out.getClaims().size());
    }
}
