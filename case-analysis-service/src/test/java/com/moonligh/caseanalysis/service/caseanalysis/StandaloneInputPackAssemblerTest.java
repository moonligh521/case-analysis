package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import com.moonligh.caseanalysis.material.MaterialArtifact;
import com.moonligh.caseanalysis.material.MaterialArtifactQuery;
import com.moonligh.caseanalysis.material.MaterialFactQuery;
import com.moonligh.caseanalysis.material.MaterialPageQualityView;
import com.moonligh.caseanalysis.material.MaterialPageView;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class StandaloneInputPackAssemblerTest {

    @Test
    void assemblesOnlyMaterialSpiViewsFactsAndSourceRefs() throws Exception {
        MaterialArtifactQuery artifacts = mock(MaterialArtifactQuery.class);
        MaterialFactQuery facts = mock(MaterialFactQuery.class);
        MaterialArtifact artifact = mock(MaterialArtifact.class);
        when(artifact.attachmentId()).thenReturn("att-1");
        when(artifact.fileName()).thenReturn("采购合同.pdf");
        when(artifact.artifactRevision()).thenReturn("ocr:1");
        when(artifact.confirmed()).thenReturn(true);
        when(artifact.confirmationRevision()).thenReturn("confirm:1");
        when(artifact.confirmedText()).thenReturn("律师确认稿：甲公司向乙公司采购设备。");
        when(artifact.pages()).thenReturn(List.of(new MaterialPageView(1, "甲公司向乙公司采购设备。", List.of())));
        when(artifact.pageQualities())
                .thenReturn(List.of(new MaterialPageQualityView(1, "SUCCESS", "甲公司向乙公司采购设备。", 0.91, false)));
        when(artifacts.findLatest("att-1")).thenReturn(Optional.of(artifact));
        when(artifacts.selection("att-1")).thenReturn(
                com.moonligh.caseanalysis.material.MaterialSelection.related());

        var ref = new CaseMaterialFactSet.EvidenceRef(
                "att-1", "采购合同.pdf", 1, 1, "fact-1", "合同价款100万元", "HIGH");
        var fact = new CaseMaterialFactSet.CaseMaterialFact(
                "case-fact-1", "AMOUNT", "contract.amount", Map.of("amount", "1000000"), List.of(ref));
        var conflict = new CaseMaterialFactSet.CaseMaterialConflict(
                "PARTY", "buyer", List.of("fact-1", "fact-2"), "名称不一致");
        when(facts.findLatestCaseFactSet("sid")).thenReturn(new CaseMaterialFactSet(
                "set-1", "sid", "v1", "CASE_READY", List.of("AMOUNT"), List.of("PAYMENT"),
                List.of("付款凭证待补"), List.of(fact), List.of(conflict)));

        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(7L)
                .attachmentIds(List.of("att-1"))
                .build();
        var sync = new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot();
        sync.setSummary("甲公司请求乙公司支付设备款。");
        sync.setAnalysisFocus("付款责任");
        sync.setCourt("冻结法院");
        sync.setJudge("冻结法官");
        doc.setSync(sync);

        StandaloneInputPack pack = new StandaloneInputPackAssembler(artifacts, facts).assemble(doc);

        assertEquals("7", pack.inputRevision());
        assertEquals("CASE_READY", pack.p02Readiness());
        assertEquals("冻结法院", pack.court());
        assertEquals("冻结法官", pack.judge());
        assertEquals(List.of("PAYMENT"), pack.missingThemes());
        assertEquals(List.of("付款凭证待补"), pack.warnings());
        assertEquals(1, pack.artifacts().size());
        assertEquals(
                "【采购合同.pdf】律师确认稿：甲公司向乙公司采购设备。",
                pack.artifacts().get(0).confirmedText());
        assertTrue(pack.artifacts().get(0).pageQualities().stream()
                .allMatch(q -> q.getClass().getRecordComponents().length <= 4));
        assertEquals(1, pack.materialFacts().size());
        assertEquals(1, pack.conflicts().size());
        assertEquals("fact-1", pack.sourceRefs().get(0).factId());
        assertEquals(1, pack.sourceRefs().get(0).pageFrom());
        assertEquals(1, pack.sourceRefs().get(0).pageTo());
        assertEquals("HIGH", pack.sourceRefs().get(0).confidence());
        assertEquals(1, pack.sourceRefs().get(0).pageNo());
        assertTrue(pack.unreadableItems().stream().anyMatch(item -> item.contains("付款凭证待补")));
        String json = new com.fasterxml.jackson.databind.ObjectMapper()
                .findAndRegisterModules()
                .writeValueAsString(pack);
        assertEquals(1, occurrences(json, "律师确认稿：甲公司向乙公司采购设备。"));
        assertTrue(!json.contains("\"text\":\"甲公司向乙公司采购设备。\""));
    }

    @Test
    void preservesSelectedAttachmentWithoutArtifactSoConfirmationGateCannotBeBypassed() {
        MaterialArtifactQuery artifacts = mock(MaterialArtifactQuery.class);
        MaterialFactQuery facts = mock(MaterialFactQuery.class);
        when(artifacts.findLatest("missing")).thenReturn(Optional.empty());
        when(artifacts.selection("missing")).thenReturn(
                com.moonligh.caseanalysis.material.MaterialSelection.related());
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(1L)
                .attachmentIds(List.of("missing"))
                .build();

        StandaloneInputPack pack = new StandaloneInputPackAssembler(artifacts, facts).assemble(doc);

        assertEquals(1, pack.artifacts().size());
        assertEquals("missing", pack.artifacts().get(0).attachmentId());
        assertTrue(!pack.artifacts().get(0).confirmed());
    }

    @Test
    void excludesLatestExcludedSelectionAndItsFacts() {
        MaterialArtifactQuery artifacts = mock(MaterialArtifactQuery.class);
        MaterialFactQuery facts = mock(MaterialFactQuery.class);
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(2L)
                .sync(new CaseSyncSnapshot())
                .attachmentIds(List.of("a1"))
                .build();
        MaterialArtifact artifact = mock(MaterialArtifact.class);
        when(artifact.attachmentId()).thenReturn("a1");
        when(artifacts.findLatest("a1")).thenReturn(Optional.of(artifact));
        when(artifacts.selection("a1")).thenReturn(
                new com.moonligh.caseanalysis.material.MaterialSelection("EXCLUDED", true, "v2"));
        var evidence = new CaseMaterialFactSet.EvidenceRef(
                "a1", "无关材料.pdf", 1, 1, "raw-1", "无关内容", "0.9");
        var fact = new CaseMaterialFactSet.CaseMaterialFact(
                "f1", "EVENT", "irrelevant", java.util.Map.of(), List.of(evidence));
        when(facts.findLatestCaseFactSet("sid")).thenReturn(new CaseMaterialFactSet(
                "set", "sid", "v2", "CASE_READY", List.of(), List.of(), List.of(),
                List.of(fact), List.of()));

        StandaloneInputPack pack = new StandaloneInputPackAssembler(artifacts, facts).assemble(doc);

        assertEquals(1, pack.artifacts().size());
        assertTrue(pack.artifacts().get(0).excluded());
        assertEquals("EXCLUDED", pack.artifacts().get(0).relevance());
        assertTrue(pack.materialFacts().isEmpty());
        assertTrue(pack.sourceRefs().isEmpty());
    }

    @Test
    void zeroFactConfirmedArtifactKeepsMaterialSpiFileName() {
        MaterialArtifactQuery artifacts = mock(MaterialArtifactQuery.class);
        MaterialFactQuery facts = mock(MaterialFactQuery.class);
        MaterialArtifact artifact = mock(MaterialArtifact.class);
        when(artifacts.selection("uuid-only")).thenReturn(
                com.moonligh.caseanalysis.material.MaterialSelection.related());
        when(artifacts.findLatest("uuid-only")).thenReturn(Optional.of(artifact));
        when(artifact.attachmentId()).thenReturn("uuid-only");
        when(artifact.fileName()).thenReturn("设备验收单.pdf");
        when(artifact.confirmed()).thenReturn(true);
        when(artifact.confirmedText()).thenReturn("设备已到货");
        when(artifact.pageQualities()).thenReturn(List.of());
        when(facts.findLatestCaseFactSet("sid")).thenReturn(new CaseMaterialFactSet(
                "set", "sid", "v1", "CASE_READY", List.of(), List.of(), List.of(), List.of(), List.of()));
        var sync = new CaseSyncSnapshot();
        var doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid").attachmentIds(List.of("uuid-only")).sync(sync).build();
        var assembler = new StandaloneInputPackAssembler(artifacts, facts);

        var projected = assembler.project(assembler.assemble(doc));

        assertEquals(List.of("设备验收单.pdf"), projected.getAttachmentFactPackNames());
        assertTrue(projected.getAttachmentDigest().get(0).startsWith("【设备验收单.pdf】"));
    }

    private static int occurrences(String value, String needle) {
        int count = 0;
        for (int at = 0; (at = value.indexOf(needle, at)) >= 0; at += needle.length()) count++;
        return count;
    }
}
