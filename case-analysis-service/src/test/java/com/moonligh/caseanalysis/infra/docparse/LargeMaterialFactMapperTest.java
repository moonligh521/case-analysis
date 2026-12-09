package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class LargeMaterialFactMapperTest {

    private final LargeMaterialFactMapper mapper = new LargeMaterialFactMapper(new ObjectMapper());

    @Test
    void mapsAcceptanceStatementToDedicatedAcceptanceFact() {
        var segment = new LargeMaterialRuntimeRepository.PageSegment(
                "segment-1", 1, 1, 1, "source-hash",
                "到货验收单：验收单位：合肥某公司，验收结论为验收合格。", "QUEUED", Map.of());

        List<LargeMaterialRuntimeRepository.AtomicFact> facts = mapper.map("验收单.pdf", segment);

        assertTrue(facts.stream().anyMatch(f -> "ACCEPTANCE".equals(f.factType())
                && f.quoteText().contains("验收合格")));
        assertTrue(facts.stream().anyMatch(f -> "PARTY".equals(f.factType())
                && f.quoteText().contains("验收单位：合肥某公司")));
    }

    @Test
    void mapsProjectAcceptanceRectificationFromConfirmedOcrFixture() throws Exception {
        String text = new ClassPathResource("fixtures/material/acceptance-rectification-project-table.txt")
                .getContentAsString(StandardCharsets.UTF_8);
        var segment = new LargeMaterialRuntimeRepository.PageSegment(
                "segment-rect", 1, 1, 2, "rect-hash", text, "SUCCEEDED", Map.of());

        List<LargeMaterialRuntimeRepository.AtomicFact> facts =
                mapper.map("酒泉科技馆航天厅(验收单)甲方给总包方验收.pdf", segment);

        ObjectMapper objectMapper = new ObjectMapper();
        assertTrue(facts.stream().anyMatch(f -> "ACCEPTANCE".equals(f.factType())
                && f.quoteText().contains("资料缺失")
                && f.quoteText().contains("培训未进行")
                && payloadJson(objectMapper, f).contains("RECTIFICATION_RISK")));
    }

    private static String payloadJson(ObjectMapper objectMapper, LargeMaterialRuntimeRepository.AtomicFact fact) {
        try {
            return objectMapper.writeValueAsString(fact.payload());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
