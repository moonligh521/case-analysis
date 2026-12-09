package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PaymentPhaseLedgerTest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class P03AcceptanceRiskEndToEndTest {

    private final P03EvidenceLedgerCompiler ledgerCompiler = new P03EvidenceLedgerCompiler(
            new ObjectMapper(),
            new ContractScenarioRouter(),
            List.of(
                    new AcceptanceEvidenceExtractor(),
                    new WarrantyEvidenceExtractor(),
                    new GenericContractEvidenceExtractor()));

    private final P03SnapshotComposer snapshotComposer = new P03SnapshotComposer(new ObjectMapper());

    @Test
    void splitRectificationFactsSurviveContradictoryNarrative() throws Exception {
        CaseSyncSnapshot sync = loadAcceptanceSync();
        P03EvidenceLedger ledger = ledgerCompiler.compile(sync);

        CaseOrganizeSnapshot narrative = new CaseOrganizeSnapshot();
        narrative.setFacts(List.of(
                "材料未载明具体验收结论",
                "[文件] 验收已完成",
                "【附件：验收单.pdf｜第 1/2 页】"));

        CaseOrganizeSnapshot out = snapshotComposer.compose(sync, ledger, narrative);

        assertTrue(out.getFacts().stream().anyMatch(f -> f.contains("验收存在整改/关联待核")));
        assertTrue(out.getFacts().stream().anyMatch(f -> f.contains("不能单独证明本合同终验合格")));
        assertFalse(out.getFacts().stream().anyMatch(f -> f.startsWith("[文件]")));
        assertFalse(out.getFacts().stream().anyMatch(f -> f.contains("【附件：") && !f.contains("资料缺失")));
        assertFalse(out.getFacts().stream().anyMatch(f -> f.contains("验收已完成")));
        assertTrue(out.getPendingChecks().stream().anyMatch(p -> p.contains("整改事项")));
    }

    @Test
    void modelCannotOverrideRiskWithNoConclusionStatement() throws Exception {
        CaseSyncSnapshot sync = loadAcceptanceSync();
        P03EvidenceLedger ledger = ledgerCompiler.compile(sync);

        CaseOrganizeSnapshot narrative = new CaseOrganizeSnapshot();
        narrative.setFacts(List.of("验收材料未载明具体验收结论，无法认定终验合格"));

        CaseOrganizeSnapshot out = snapshotComposer.compose(sync, ledger, narrative);

        assertTrue(out.getFacts().stream().anyMatch(f -> f.contains("部分设备资料缺失")));
        assertTrue(out.getFacts().stream().anyMatch(f -> f.contains("培训未进行")));
    }

    @Test
    void mapperFactPackFlowsThroughP03WithRectificationRisk() throws Exception {
        com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
        com.moonligh.caseanalysis.infra.docparse.LargeMaterialFactMapper factMapper =
                new com.moonligh.caseanalysis.infra.docparse.LargeMaterialFactMapper(objectMapper);
        String ocr = new ClassPathResource("fixtures/material/acceptance-rectification-project-table.txt")
                .getContentAsString(StandardCharsets.UTF_8);
        var segment = new com.moonligh.caseanalysis.infra.docparse.LargeMaterialRuntimeRepository.PageSegment(
                "seg-e2e", 1, 1, 2, "e2e-hash", ocr, "SUCCEEDED", java.util.Map.of());
        String fileName = "酒泉科技馆航天厅(验收单)甲方给总包方验收.pdf";
        var atomicFacts = factMapper.map(fileName, segment);
        java.util.List<java.util.Map<String, Object>> factRows = new java.util.ArrayList<>();
        for (var fact : atomicFacts) {
            java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("factId", fact.factId());
            row.put("type", fact.factType());
            row.put("key", fact.factKey());
            row.put("pageFrom", fact.pageFrom());
            row.put("pageTo", fact.pageTo());
            row.put("quote", fact.quoteText());
            row.put("confidence", fact.confidence());
            row.put("status", fact.status());
            row.put("payload", fact.payload());
            factRows.add(row);
        }
        String acceptancePack = objectMapper.writeValueAsString(java.util.Map.of(
                "fileName", fileName,
                "facts", factRows));

        CaseSyncSnapshot sync = PaymentPhaseLedgerTest.pageFactsSync();
        sync.setAttachmentFactPackNames(java.util.List.of("采购合同.pdf", fileName));
        sync.setAttachmentFactPacks(java.util.List.of(
                sync.getAttachmentFactPacks().get(0), acceptancePack));

        P03EvidenceLedger ledger = ledgerCompiler.compile(sync);
        CaseOrganizeSnapshot narrative = new CaseOrganizeSnapshot();
        narrative.setFacts(List.of("材料未载明具体验收结论"));
        CaseOrganizeSnapshot out = snapshotComposer.compose(sync, ledger, narrative);

        assertTrue(out.getFacts().stream().anyMatch(f -> f.contains("验收存在整改/关联待核")));
        assertTrue(out.getFacts().stream().anyMatch(f -> f.contains("不能单独证明本合同终验合格")));
        assertTrue(out.getPendingChecks().stream().anyMatch(p -> p.contains("整改完成")
                && p.contains("复验") && p.contains("终验材料")));
        assertFalse(out.getFacts().stream().anyMatch(f -> f.startsWith("[文件]")));
        assertEquals(4, ledger.paymentPhases().size());
        assertEquals("3.1", ledger.paymentPhases().get(0).getPhase());
    }

    private CaseSyncSnapshot loadAcceptanceSync() throws Exception {
        String pack = new ClassPathResource("fixtures/p03/acceptance-rectification-split-fact-pack.json")
                .getContentAsString(StandardCharsets.UTF_8);
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("买卖合同纠纷，主张货款");
        sync.setAttachmentFactPackNames(List.of("酒泉科技馆航天厅(验收单)甲方给总包方验收.pdf"));
        sync.setAttachmentFactPacks(List.of(pack));
        return sync;
    }
}
