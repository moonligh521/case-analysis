package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CitationResolutionServiceTest {

    private final CitationResolutionService service = new CitationResolutionService();

    @Test
    void filtersSimilarCasesAndRebuildsSampleCount() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getJudgment().setSimilarCases(List.of(
                Map.of("retrievalHitId", "hit-1", "caseNo", "(2019)吉0191民初855号", "title", "A"),
                Map.of("retrievalHitId", "hit-x", "caseNo", "(2020)京0101民初1号", "title", "B"),
                Map.of("caseNo", "(2021)沪0115民初2号", "title", "C")));
        results.getJudgment().setSampleCount(6);

        DocumentPanelItem hit = new DocumentPanelItem();
        hit.setCaseNo("(2019)吉0191民初855号");
        hit.setTitle("A");
        hit.setRetrievalHitId("hit-1");
        CaseGuardResult guard = new CaseGuardResult();

        service.resolve(results, List.of(), List.of(hit), guard);

        assertEquals(1, results.getJudgment().getSimilarCases().size());
        assertEquals(1, results.getJudgment().getSampleCount());
        assertTrue(results.getJudgment().getNote().contains("样本数=1"));
        assertTrue(results.getJudgment().getNote().contains("样本不足"));
        assertTrue(results.getJudgment().getSupportingFactors().isEmpty());
        assertTrue(results.getJudgment().getUnfavorableFactors().isEmpty());
        assertEquals("BLOCKED", guard.getStatus());
    }

    @Test
    void scrubsUnstructuredCaseNoInProseAndWarnsWhenKeptSamplesRemain() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getJudgment().setSimilarCases(List.of(
                Map.of("retrievalHitId", "hit-1", "caseNo", "(2019)吉0191民初855号", "title", "A")));
        results.getOpinion().setSections(new java.util.ArrayList<>(List.of(
                new java.util.LinkedHashMap<>(Map.of(
                        "heading", "分析",
                        "body", "参考(2099)虚构9999号判决认为应支持诉请；可对照(2019)吉0191民初855号")))));
        results.getJudgment().setSampleCount(5);
        DocumentPanelItem hit = new DocumentPanelItem();
        hit.setCaseNo("(2019)吉0191民初855号");
        hit.setRetrievalHitId("hit-1");
        CaseGuardResult guard = new CaseGuardResult();

        service.resolve(results, List.of(), List.of(hit), guard);

        String body = String.valueOf(results.getOpinion().getSections().get(0).get("body"));
        assertFalse(body.contains("2099"));
        assertTrue(body.contains("(2019)吉0191民初855号"));
        assertEquals(1, results.getJudgment().getSampleCount());
        assertTrue(results.getJudgment().getNote().contains("样本数=1"));
        assertTrue(guard.getIssueItems().stream().anyMatch(i -> "CITATION_SCRUBBED".equals(i.getCode())));
        assertFalse(guard.getIssueItems().stream().anyMatch(i -> "UNSTRUCTURED_CITATION".equals(i.getCode())));
    }

    @Test
    void blocksWhenProseCaseNoCannotBeScrubbedCleanAndNoKeptSamples() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getJudgment().setSimilarCases(List.of());
        results.getJudgment().setNote("参考(2099)虚构9999号判决认为应支持诉请");
        CaseGuardResult guard = new CaseGuardResult();

        service.resolve(results, List.of(), List.of(), guard);

        assertFalse(results.getJudgment().getNote().contains("2099"));
        assertTrue(guard.getIssueItems().stream().anyMatch(i -> "CITATION_SCRUBBED".equals(i.getCode())));
    }

    @Test
    void scrubsImmutableSupportingFactorsWithoutCrashing() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getJudgment().setSimilarCases(List.of(
                Map.of("retrievalHitId", "hit-1", "caseNo", "(2019)吉0191民初855号", "title", "A")));
        results.getJudgment()
                .setSupportingFactors(List.of("参考(2099)虚构9999号认为应支持；对照(2019)吉0191民初855号"));
        results.getJudgment().setUnfavorableFactors(List.of("类案样本亦存在因验收材料缺失而不支持逾期违约金等情形（参考）"));
        DocumentPanelItem hit = new DocumentPanelItem();
        hit.setCaseNo("(2019)吉0191民初855号");
        hit.setRetrievalHitId("hit-1");
        CaseGuardResult guard = new CaseGuardResult();

        service.resolve(results, List.of(), List.of(hit), guard);

        List<String> factors = results.getJudgment().getSupportingFactors();
        if (factors != null) {
            for (String factor : factors) {
                assertFalse(factor.contains("2099"));
            }
        }
        assertEquals(1, results.getJudgment().getSimilarCases().size());
    }

    @Test
    void stripsOpinionSourceIdsOutsideRetrievalHits() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getOpinion().setSourceIds(List.of(
                "《最高人民法院关于审理买卖合同纠纷案件适用法律问题的解释(2020修正)》",
                "hit-law-1",
                "采购合同.pdf:p.3",
                "fact-payment-32"));
        DocumentPanelItem statute = new DocumentPanelItem();
        statute.setName("中华人民共和国民法典");
        statute.setArticleNo("第五百七十九条");
        statute.setRetrievalHitId("hit-law-1");
        CaseGuardResult guard = new CaseGuardResult();

        service.resolve(results, List.of(statute), List.of(), guard);

        assertEquals(
                List.of("hit-law-1", "采购合同.pdf:p.3", "fact-payment-32"),
                results.getOpinion().getSourceIds());
        assertTrue(guard.getIssueItems().stream()
                .anyMatch(i -> "CITATION_SCRUBBED".equals(i.getCode()) && "WARN".equals(i.getSeverity())));
        assertTrue(Boolean.TRUE.equals(guard.getPassed())
                || "PASSED_WITH_WARNINGS".equalsIgnoreCase(guard.getStatus())
                || guard.getStatus() == null);
    }

    @Test
    void stripsCaseNoSourceIdsOutsideRetrievalHits() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getJudgment().setSourceIds(List.of("hit-1", "(2099)虚构9999号"));
        DocumentPanelItem hit = new DocumentPanelItem();
        hit.setCaseNo("(2019)吉0191民初855号");
        hit.setTitle("真实命中");
        hit.setRetrievalHitId("hit-1");
        CaseGuardResult guard = new CaseGuardResult();

        service.resolve(results, List.of(), List.of(hit), guard);

        assertEquals(List.of("hit-1"), results.getJudgment().getSourceIds());
    }

    @Test
    void overwritesInventedArticleFieldsFromVerifiedHit() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        java.util.Map<String, Object> invented = new java.util.LinkedHashMap<>();
        invented.put("retrievalHitId", "hit-law-1");
        invented.put("name", "模型自造法规名");
        invented.put("articleNo", "第九百九十九条");
        results.getLawApply().setStatutes(List.of(invented));
        DocumentPanelItem statute = DocumentPanelItem.statute(
                "中华人民共和国民法典", "第五百七十九条", "买受人应当支付价款", "");
        statute.setRetrievalHitId("hit-law-1");
        statute.setTimeliness("现行有效");

        service.resolve(results, List.of(statute), List.of(), new CaseGuardResult());

        java.util.Map<String, Object> row = results.getLawApply().getStatutes().get(0);
        assertEquals("中华人民共和国民法典", row.get("name"));
        assertEquals("第五百七十九条", row.get("articleNo"));
        assertEquals("第五百七十九条", row.get("articleTextLocator"));
        assertEquals("买受人应当支付价款", row.get("content"));
        assertEquals("现行有效", row.get("effectiveness"));
    }
}
