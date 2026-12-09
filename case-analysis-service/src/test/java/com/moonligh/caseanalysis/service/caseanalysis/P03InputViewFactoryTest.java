package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.MaterialArtifactEntry;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class P03InputViewFactoryTest {

    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    @Test
    void createsLosslessLocalViewWithoutMutatingPersistedSync() throws Exception {
        CaseSyncSnapshot persisted = new CaseSyncSnapshot();
        persisted.setSummary("旧摘要");
        persisted.setCourt("上海市浦东新区人民法院");
        persisted.setJudge("张法官");
        var evidence = new CaseMaterialFactSet.EvidenceRef(
                "a1", "采购合同.pdf", 3, 4, "raw-f1", "价款100万元", "0.97");
        var fact = new CaseMaterialFactSet.CaseMaterialFact(
                "case-f1", "AMOUNT", "1000000",
                Map.of("amount", "1000000", "currency", "CNY"), List.of(evidence));
        StandaloneInputPack pack = new StandaloneInputPack(
                "sid", "7", Instant.now(), "冻结摘要", "付款责任", "原告", "请求付款",
                "CASE_READY",
                List.of(new MaterialArtifactEntry(
                        "a1", "ocr:1", "confirm:1", true, "RELATED", false,
                        "【采购合同.pdf】确认稿摘要", List.of())),
                List.of(fact), List.of(), List.of(), List.of(), List.of(),
                List.of(new SourceRef("a1", "采购合同.pdf", 3, 4, "raw-f1", "价款100万元", "0.97")),
                "冻结法院", "冻结法官");
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid").sync(persisted).standaloneInputPack(pack).build();

        CaseSyncSnapshot view = new P03InputViewFactory(mapper).create(doc);

        assertSame(persisted, doc.getSync());
        assertEquals("冻结摘要", view.getSummary());
        persisted.setCourt("运行期修改法院");
        persisted.setJudge("运行期修改法官");
        assertEquals("冻结法院", view.getCourt());
        assertEquals("冻结法官", view.getJudge());
        assertEquals("【采购合同.pdf】确认稿摘要", view.getAttachmentDigest().get(0));
        String factPack = view.getAttachmentFactPacks().get(0);
        assertEquals("1000000", mapper.readTree(factPack).path("facts").get(0)
                .path("payload").path("amount").asText());
        assertEquals("采购合同.pdf", mapper.readTree(factPack).path("facts").get(0)
                .path("evidenceRefs").get(0).path("fileName").asText());
        assertEquals("a1", mapper.readTree(factPack).path("attachmentId").asText());
        assertEquals("采购合同.pdf", mapper.readTree(factPack).path("fileName").asText());
        assertEquals("价款100万元", mapper.readTree(factPack).path("facts").get(0).path("quote").asText());
        assertEquals(3, mapper.readTree(factPack).path("facts").get(0).path("pageFrom").asInt());
    }

    @Test
    void appliesDigestPerItemAndTotalBudgets() {
        String longText = "付款100万元\n".repeat(5_000);
        List<MaterialArtifactEntry> artifacts = java.util.stream.IntStream.range(0, 10)
                .mapToObj(i -> new MaterialArtifactEntry(
                        "a" + i, "ocr:" + i, "c:" + i, true, "RELATED", false,
                        "【材料" + i + ".pdf】" + longText, List.of()))
                .toList();
        StandaloneInputPack pack = new StandaloneInputPack(
                "sid", "1", Instant.now(), "事件", "目标", "原告", "请求付款",
                "CASE_READY", artifacts, List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid").sync(new CaseSyncSnapshot()).standaloneInputPack(pack).build();

        CaseSyncSnapshot view = new P03InputViewFactory(mapper).create(doc);

        int max = view.getAttachmentDigest().stream().mapToInt(String::length).max().orElse(0);
        int total = view.getAttachmentDigest().stream().mapToInt(String::length).sum();
        assertTrue(max <= 4_000, "max=" + max);
        assertTrue(total <= 24_000, "total=" + total);
    }
}
