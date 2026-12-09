package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

class MaterialKeyFactsMergerTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void mergesArraysWithoutSilentlyDiscardingDifferentFacts() throws Exception {
        JsonNode first = mapper.readTree("{\"parties\":[{\"name\":\"甲公司\",\"sourcePages\":[1]}],\"events\":[{\"date\":\"2022-01-01\",\"sourcePages\":[1]}]}");
        JsonNode second = mapper.readTree("{\"parties\":[{\"name\":\"乙公司\",\"sourcePages\":[2]}],\"events\":[{\"date\":\"2022-02-01\",\"sourcePages\":[2]}]}");

        var merged = MaterialKeyFactsMerger.merge(mapper, List.of(first, second), false);

        assertEquals("MATERIAL_KEY_FACTS_V1", merged.path("schemaVersion").asText());
        assertEquals(2, merged.path("parties").size());
        assertEquals(2, merged.path("events").size());
        assertTrue(MaterialKeyFactsMerger.renderCompact(merged, "合同.pdf").contains("甲公司"));
    }

    @Test
    void renderCompactOmitsUncertaintiesSection() throws Exception {
        JsonNode facts = mapper.readTree("""
                {
                  "parties":[{"name":"甲公司"}],
                  "transaction":{"contractAmounts":[{"amount":"1500000元"}]},
                  "events":[{"eventType":"ACCEPTANCE","description":"验收合格"}],
                  "uncertainties":[{"field":"party","reason":"OCR残缺"}]
                }
                """);
        String compact = MaterialKeyFactsMerger.renderCompact(facts, "采购合同.pdf");
        assertTrue(compact.contains("甲公司"));
        assertTrue(compact.contains("交易/合同") || compact.contains("1500000"));
        org.junit.jupiter.api.Assertions.assertFalse(compact.contains("【存疑】"));
        org.junit.jupiter.api.Assertions.assertFalse(compact.contains("OCR残缺"));
    }

    @Test
    void contractSlotGapsDetectMissingPartyAndMoney() throws Exception {
        JsonNode empty = mapper.readTree("{\"schemaVersion\":\"MATERIAL_KEY_FACTS_V1\"}");
        var gaps = MaterialKeyFactsMerger.contractSlotGaps(empty);
        assertTrue(gaps.contains("主体"));
        assertTrue(gaps.contains("价款或付款"));
    }

    @Test
    void invalidModelOutputIsRejected() {
        assertEquals(null, MaterialKeyFactsMerger.parse(mapper, "not json"));
    }

    @Test
    void parsesJsonWrappedInMarkdownFence() throws Exception {
        String raw = "```json\n{\"schemaVersion\":\"MATERIAL_KEY_FACTS_V1\",\"parties\":[]}\n```";
        JsonNode node = MaterialKeyFactsMerger.parse(mapper, raw);
        assertEquals("MATERIAL_KEY_FACTS_V1", node.path("schemaVersion").asText());
    }

    @Test
    void parsesJsonWithLeadingProse() throws Exception {
        String raw = "以下为提取结果：\n{\"schemaVersion\":\"MATERIAL_KEY_FACTS_V1\",\"parties\":[{\"name\":\"甲\"}]}\n完";
        JsonNode node = MaterialKeyFactsMerger.parse(mapper, raw);
        assertEquals(1, node.path("parties").size());
    }

    @Test
    void stillRejectsUnrecoverableGarbage() {
        assertEquals(null, MaterialKeyFactsMerger.parse(mapper, "```\nnot an object\n```"));
    }
}
