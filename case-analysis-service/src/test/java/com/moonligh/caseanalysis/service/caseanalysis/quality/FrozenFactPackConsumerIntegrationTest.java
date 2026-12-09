package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.MaterialArtifactEntry;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import com.moonligh.caseanalysis.service.caseanalysis.P03InputViewFactory;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FrozenFactPackConsumerIntegrationTest {

    @Test
    void producerCreatesAlignedPerAttachmentPacksConsumedByCatalogAndAcceptanceExtractor() {
        var contractEvidence = new CaseMaterialFactSet.EvidenceRef(
                "contract", "采购合同.pdf", 2, 2, "raw-pay", "付款比例30%", "0.95");
        var acceptanceEvidence = new CaseMaterialFactSet.EvidenceRef(
                "accept", "验收单.pdf", 5, 6, "raw-accept", "设备到货验收合格", "0.93");
        var payment = new CaseMaterialFactSet.CaseMaterialFact(
                "pay-f1", "PAYMENT", "phase1", Map.of("ratio", "30%"),
                List.of(contractEvidence));
        var acceptance = new CaseMaterialFactSet.CaseMaterialFact(
                "accept-f1", "ACCEPTANCE", "arrival", Map.of("kind", "ARRIVAL"),
                List.of(acceptanceEvidence));
        StandaloneInputPack pack = new StandaloneInputPack(
                "sid", "1", Instant.now(), "事件", "验收与付款", "原告", "请求付款",
                "CASE_READY",
                List.of(
                        entry("contract", "【采购合同.pdf】付款比例30%"),
                        entry("accept", "【验收单.pdf】设备到货验收合格")),
                List.of(payment, acceptance), List.of(), List.of(), List.of(), List.of(),
                List.of(
                        new SourceRef("contract", "采购合同.pdf", 2, 2, "raw-pay", "付款比例30%", "0.95"),
                        new SourceRef("accept", "验收单.pdf", 5, 6, "raw-accept", "设备到货验收合格", "0.93")),
                "法院", "法官");
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid").sync(new CaseSyncSnapshot()).standaloneInputPack(pack).build();

        CaseSyncSnapshot sync = new P03InputViewFactory(new ObjectMapper()).create(doc);

        assertEquals(2, sync.getAttachmentDigest().size());
        assertEquals(2, sync.getAttachmentFactPacks().size());
        assertEquals(List.of("采购合同.pdf", "验收单.pdf"), sync.getAttachmentFactPackNames());
        var records = new AttachmentEvidenceCatalog().fromSync(sync);
        assertEquals("contract", records.get(0).getAttachmentId());
        assertTrue(records.get(0).getFactIds().contains("pay-f1"));
        assertEquals(2, records.get(0).getPageRanges().get(0).getFrom());
        var accepted = new AcceptanceEvidenceExtractor().extract(sync);
        assertTrue(accepted.stream().anyMatch(f ->
                "accept-f1".equals(f.sourceFactId())
                        && f.text().contains("设备到货验收合格")
                        && Integer.valueOf(5).equals(f.pageNo())));
    }

    @Test
    void projectionKeepsAllIncludedAttachmentsAndLastFactsAfterDigestBudgetExhaustion() {
        List<MaterialArtifactEntry> artifacts = new ArrayList<>();
        List<SourceRef> refs = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            String id = "attachment-" + i;
            String name = "材料-" + i + ".pdf";
            artifacts.add(new MaterialArtifactEntry(
                    id, "ocr:" + i, "confirm:" + i, true,
                    "RELATED", false, "确认正文".repeat(1_500), List.of(), name));
            refs.add(new SourceRef(id, name, 1, 1, "raw-" + i, "引文-" + i, "0.9"));
        }
        var lastEvidence = new CaseMaterialFactSet.EvidenceRef(
                "attachment-11", "材料-11.pdf", 8, 9, "raw-last", "最后附件关键事实", "0.99");
        var crossEvidence = new CaseMaterialFactSet.EvidenceRef(
                "attachment-0", "材料-0.pdf", 1, 1, "raw-first", "首附件关联引文", "0.88");
        var lastFact = new CaseMaterialFactSet.CaseMaterialFact(
                "last-fact", "ACCEPTANCE", "last", Map.of("kind", "ARRIVAL"),
                List.of(lastEvidence, crossEvidence));
        StandaloneInputPack pack = new StandaloneInputPack(
                "sid", "2", Instant.now(), "事件", "验收", "原告", "请求付款", "CASE_READY",
                artifacts, List.of(lastFact), List.of(), List.of(), List.of(), List.of(), refs, "法院", "法官");
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid").standaloneInputPack(pack).build();

        CaseSyncSnapshot sync = new P03InputViewFactory(new ObjectMapper()).create(doc);
        doc.setSync(sync);

        assertEquals(12, sync.getAttachmentDigest().size());
        assertEquals(12, sync.getAttachmentFactPacks().size());
        assertEquals(12, sync.getAttachmentFactPackNames().size());
        assertEquals("材料-11.pdf", sync.getAttachmentFactPackNames().get(11));
        try {
            assertEquals(2, new ObjectMapper().readTree(sync.getAttachmentFactPacks().get(11))
                    .path("facts").get(0).path("evidenceRefs").size());
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        assertTrue(AllowedSourceIdCatalog.from(doc).contains("last-fact"));
        var records = new AttachmentEvidenceCatalog().fromSync(sync);
        assertTrue(records.get(11).getFactIds().contains("last-fact"));
        assertEquals(8, records.get(11).getPageRanges().get(0).getFrom());
    }

    @Test
    void zeroFactConfirmedAttachmentStillUsesSpiFileNameForDigestAndGate() {
        var entry = new MaterialArtifactEntry(
                "6f9702572b3946ecb2f9", "ocr:1", "confirm:1", true,
                "RELATED", false, "律师确认正文", List.of(), "设备验收单.pdf");
        StandaloneInputPack pack = new StandaloneInputPack(
                "sid", "3", Instant.now(), "事件", "验收", "原告", "确认验收", "CASE_READY",
                List.of(entry), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), "法院", "法官");

        CaseSyncSnapshot sync = new P03InputViewFactory(new ObjectMapper()).create(pack);

        assertEquals(List.of("设备验收单.pdf"), sync.getAttachmentFactPackNames());
        assertTrue(sync.getAttachmentDigest().get(0).startsWith("【设备验收单.pdf】"));
        assertTrue(EvidenceAttachmentGate.matchesUpload(
                "设备验收单.pdf", EvidenceAttachmentGate.allowedNames(sync)));
    }

    private static MaterialArtifactEntry entry(String id, String digest) {
        return new MaterialArtifactEntry(
                id, "ocr:" + id, "confirm:" + id, true,
                "RELATED", false, digest, List.of());
    }
}
