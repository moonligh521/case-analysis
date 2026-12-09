package com.moonligh.caseanalysis.service.caseanalysis.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ClaimBullet;
import com.moonligh.caseanalysis.domain.caseanalysis.model.DisputeInputView;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactBullet;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NormalizedOrganize;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 阶段投影器单测：P04 用编号要点而非原始梳理 dump，P05 JSON 只带相关要点与裁剪检索。
 */
class CaseAnalysisStageProjectorTest {

    /** 被测投影器，无 Spring 容器依赖。 */
    private final CaseAnalysisStageProjector projector = new CaseAnalysisStageProjector();

    /** JSON 断言用的序列化器。 */
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void projectDisputeInput_usesBulletsNotRawDump() {
        /** 构造仅含案由与一条事实要点的整理结果。 */
        NormalizedOrganize n = new NormalizedOrganize();
        n.setCauseName("技术合同纠纷");
        FactBullet f = new FactBullet();
        f.setId("F01");
        f.setText("2022-07-11 签订采购合同");
        n.setFactBullets(List.of(f));
        /** 投影为 P04 入参视图。 */
        DisputeInputView v = projector.projectDisputeInput(n);
        assertEquals("技术合同纠纷", v.getCauseName());
        assertEquals(List.of("F01 [AI分析] 2022-07-11 签订采购合同"), v.getFactBullets());
        assertEquals(80, v.getRules().get("factBasisMaxChars"));
    }

    @Test
    void projectDisputeInput_mapsPartiesClaimsConflictsAndRules() {
        /** 完整整理结果：当事人、请求、冲突都要进视图。 */
        NormalizedOrganize n = new NormalizedOrganize();
        n.setCauseName("技术合同纠纷");
        n.setCauseCode("T");
        n.setPlaintiffs(List.of("苏州A公司"));
        n.setDefendants(List.of("合肥B公司"));
        n.setThirdParties(List.of());
        FactBullet f = new FactBullet();
        f.setId("F05");
        f.setText("质保起算日按验收");
        FactBullet f2 = new FactBullet();
        f2.setId("F06");
        f2.setText("质保起算日按交付");
        n.setFactBullets(List.of(f, f2));
        ClaimBullet c = new ClaimBullet();
        c.setId("C01");
        c.setText("请求支付余款");
        n.setClaimBullets(List.of(c));
        Map<String, Object> conflict = new LinkedHashMap<>();
        conflict.put("topic", "质保起算日");
        conflict.put("bulletIds", List.of("F05", "F06"));
        n.setConflicts(List.of(conflict));

        DisputeInputView v = projector.projectDisputeInput(n);

        assertEquals("T", v.getCauseCode());
        assertEquals(List.of("苏州A公司"), v.getParties().get("plaintiffs"));
        assertEquals(List.of("合肥B公司"), v.getParties().get("defendants"));
        assertEquals(List.of(), v.getParties().get("thirdParties"));
        assertEquals(List.of("C01 请求支付余款"), v.getClaimBullets());
        assertEquals(1, v.getConflicts().size());
        assertTrue(v.getConflicts().get(0).contains("质保起算日"));
        assertTrue(v.getConflicts().get(0).contains("F05"));
        assertTrue(v.getConflicts().get(0).contains("F06"));
        assertEquals(6, v.getRules().get("maxDisputes"));
        assertEquals(30, v.getRules().get("titleMaxChars"));
        assertEquals(60, v.getRules().get("retrievalQueryMaxChars"));
        assertEquals(Boolean.TRUE, v.getRules().get("elaborationMustBeEmpty"));
    }

    @Test
    void projectDisputeInput_nullYieldsEmptyViewWithRules() {
        /** 空整理仍要带规则，避免下游 NPE。 */
        DisputeInputView v = projector.projectDisputeInput(null);
        assertNotNull(v);
        assertTrue(v.getFactBullets() == null || v.getFactBullets().isEmpty());
        assertEquals(80, v.getRules().get("factBasisMaxChars"));
    }

    @Test
    void projectDisputeElaborateJson_includesRelatedBulletsAndSlimHits() throws Exception {
        /** 整理结果含相关与无关要点，检验关键词重叠切片。 */
        NormalizedOrganize n = new NormalizedOrganize();
        FactBullet relatedFact = new FactBullet();
        relatedFact.setId("F01");
        relatedFact.setText("买方逾期未付货款");
        FactBullet unrelatedFact = new FactBullet();
        unrelatedFact.setId("F02");
        unrelatedFact.setText("质保期自验收合格之日起算");
        n.setFactBullets(List.of(relatedFact, unrelatedFact));
        ClaimBullet relatedClaim = new ClaimBullet();
        relatedClaim.setId("C01");
        relatedClaim.setText("请求支付剩余货款");
        ClaimBullet unrelatedClaim = new ClaimBullet();
        unrelatedClaim.setId("C02");
        unrelatedClaim.setText("请求确认质保起算日");
        n.setClaimBullets(List.of(relatedClaim, unrelatedClaim));

        CaseDisputeItem d = new CaseDisputeItem();
        d.setId("d1");
        d.setTitle("货款是否已付");
        d.setFactBasis("合同约定付款后买方未付");
        d.setRetrievalQuery("买卖合同货款");
        d.setElaboration("P05前可忽略");

        /** 检索正文超过 200 字，投影后必须裁剪。 */
        Map<String, Object> statute = new LinkedHashMap<>();
        statute.put("name", "民法典");
        statute.put("articleNo", "第509条");
        statute.put("content", "x".repeat(250));
        Map<String, Object> kase = new LinkedHashMap<>();
        kase.put("caseNo", "(2020)最高法民终1号");
        kase.put("title", "某买卖合同纠纷");
        kase.put("summary", "y".repeat(250));
        Map<String, Object> hits = new LinkedHashMap<>();
        hits.put("statutes", List.of(statute));
        hits.put("cases", List.of(kase));
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", "d1");
        row.put("hits", hits);

        String json = projector.projectDisputeElaborateJson(n, List.of(d), List.of(row), objectMapper);
        JsonNode root = objectMapper.readTree(json);
        assertTrue(root.has("disputes"));
        assertEquals(800, root.get("rules").get("elaborationMaxChars").asInt());
        JsonNode first = root.get("disputes").get(0);
        assertEquals("d1", first.get("id").asText());
        assertEquals("货款是否已付", first.get("title").asText());
        assertFalse(first.has("elaboration") && first.get("elaboration").asText().length() > 0);
        String facts = first.get("relatedFactBullets").toString();
        assertTrue(facts.contains("F01"));
        assertFalse(facts.contains("F02"));
        String claims = first.get("relatedClaims").toString();
        assertTrue(claims.contains("C01"));
        assertFalse(claims.contains("C02"));
        JsonNode statuteNode = first.get("retrievalHits").get("statutes").get(0);
        assertTrue(statuteNode.get("content").asText().length() <= 200);
        JsonNode caseNode = first.get("retrievalHits").get("cases").get(0);
        assertTrue(caseNode.get("summary").asText().length() <= 200);
    }

    @Test
    void projectDisputeElaborateJson_capsRetrievalHitsAfterSlim() throws Exception {
        NormalizedOrganize n = new NormalizedOrganize();
        FactBullet fact = new FactBullet();
        fact.setId("F01");
        fact.setText("买方逾期未付货款");
        n.setFactBullets(List.of(fact));

        CaseDisputeItem d = new CaseDisputeItem();
        d.setId("d1");
        d.setTitle("货款是否已付");
        d.setFactBasis("合同约定付款后买方未付");
        d.setRetrievalQuery("买卖合同货款");

        List<Map<String, Object>> statutes = new java.util.ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("name", "法规" + i);
            s.put("articleNo", "第" + i + "条");
            s.put("content", "内容" + i);
            statutes.add(s);
        }
        List<Map<String, Object>> cases = new java.util.ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("caseNo", "(2024)民终" + i + "号");
            c.put("title", "案例" + i);
            c.put("summary", "要旨" + i);
            cases.add(c);
        }
        Map<String, Object> hits = new LinkedHashMap<>();
        hits.put("statutes", statutes);
        hits.put("cases", cases);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", "d1");
        row.put("hits", hits);

        String json = projector.projectDisputeElaborateJson(n, List.of(d), List.of(row), objectMapper);
        JsonNode first = objectMapper.readTree(json).get("disputes").get(0);
        JsonNode slimStatutes = first.get("retrievalHits").get("statutes");
        JsonNode slimCases = first.get("retrievalHits").get("cases");
        assertEquals(4, slimStatutes.size());
        assertEquals(3, slimCases.size());
        assertEquals("法规1", slimStatutes.get(0).get("name").asText());
        assertEquals("法规4", slimStatutes.get(3).get("name").asText());
        assertEquals("案例1", slimCases.get(0).get("title").asText());
        assertEquals("案例3", slimCases.get(2).get("title").asText());
    }
}
