package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 结果19：引用闭环 / 样本数 / P08 空壳 / P09 计数 / 主体冲突。 */
class Result19HardGatesTest {

    private final CitationResolutionService resolutionService = new CitationResolutionService();
    private final CitationExactHitGate citationGate = new CitationExactHitGate(resolutionService);

    @Test
    void dropsStatuteAndCaseRowsWithoutRetrievalHitIdEvenIfNameMatches() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getLawApply().setStatutes(List.of(Map.of(
                "name", "中华人民共和国民法典",
                "articleNo", "第五百七十九条")));
        results.getJudgment().setSimilarCases(List.of(Map.of(
                "caseNo", "(2019)吉0191民初855号",
                "title", "命中案")));
        results.getJudgment().setSampleCount(6);

        DocumentPanelItem statute = DocumentPanelItem.statute("中华人民共和国民法典", "第五百七十九条", "", "");
        statute.setRetrievalHitId("hit-law-1");
        DocumentPanelItem caseHit = new DocumentPanelItem();
        caseHit.setCaseNo("(2019)吉0191民初855号");
        caseHit.setTitle("命中案");
        caseHit.setRetrievalHitId("hit-case-1");
        CaseGuardResult guard = new CaseGuardResult();

        citationGate.enforce(results, List.of(statute), List.of(caseHit), guard);

        assertTrue(results.getLawApply().getStatutes().isEmpty());
        assertTrue(results.getJudgment().getSimilarCases().isEmpty());
        assertEquals(0, results.getJudgment().getSampleCount());
        assertEquals("BLOCKED", guard.getStatus());
    }

    @Test
    void keepsOnlyRowsWithMatchingRetrievalHitIdAndRebuildsSampleCount() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getLawApply().setStatutes(List.of(
                Map.of("retrievalHitId", "hit-law-1", "name", "中华人民共和国民法典", "articleNo", "第五百七十九条"),
                Map.of("retrievalHitId", "hit-law-missing", "name", "法释〔2024〕11号", "articleNo", "")));
        results.getJudgment().setSimilarCases(List.of(
                Map.of("retrievalHitId", "hit-case-1", "caseNo", "(2019)吉0191民初855号", "title", "A"),
                Map.of("retrievalHitId", "hit-case-x", "caseNo", "(2099)虚构9999号", "title", "B"),
                Map.of("caseNo", "(2015)谢民二初字第00057号", "title", "无hitId")));
        results.getJudgment().setSampleCount(6);
        results.getJudgment().setNote("样本数=6；另见(2099)虚构9999号");

        DocumentPanelItem statute = DocumentPanelItem.statute("中华人民共和国民法典", "第五百七十九条", "", "");
        statute.setRetrievalHitId("hit-law-1");
        DocumentPanelItem caseHit = new DocumentPanelItem();
        caseHit.setCaseNo("(2019)吉0191民初855号");
        caseHit.setTitle("A");
        caseHit.setRetrievalHitId("hit-case-1");
        CaseGuardResult guard = new CaseGuardResult();

        citationGate.enforce(results, List.of(statute), List.of(caseHit), guard);

        assertEquals(1, results.getLawApply().getStatutes().size());
        assertEquals("hit-law-1", results.getLawApply().getStatutes().get(0).get("retrievalHitId"));
        assertEquals(1, results.getJudgment().getSimilarCases().size());
        assertEquals(1, results.getJudgment().getSampleCount());
        assertTrue(results.getJudgment().getNote().contains("样本数=1"));
        assertFalse(results.getJudgment().getNote().contains("样本数=6"));
        assertFalse(results.getJudgment().getNote().contains("2099"));
        assertTrue(guard.getIssueItems().stream().anyMatch(i -> "CITATION_SCRUBBED".equals(i.getCode())));
    }

    @Test
    void evidenceBoundOpinionFallbackIsPublishableInsteadOfEmptyShell() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getOpinion().setTitle("法律意见");
        results.getOpinion().setSections(List.of(Map.of("heading", "声明", "body", CaseAnalysisResults.AI_DISCLAIMER)));

        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase("3.1");
        phase.setSource("采购合同.pdf:p.3");
        organize.setPaymentPhases(List.of(phase));

        DocumentPanelItem statute = DocumentPanelItem.statute("中华人民共和国民法典", "第五百七十九条", "", "");
        statute.setRetrievalHitId("hit-law-1");
        CaseGuardResult guard = new CaseGuardResult();

        new MinimumDeliverableGate(new OpinionFallback(), new ExtendFallback())
                .enforce(results, organize, List.of(statute), List.of(), guard);

        assertTrue(results.getOpinion().getSections().stream()
                .map(section -> String.valueOf(section.get("body")))
                .anyMatch(body -> body.contains("仅可作为待核")));
        assertFalse(guard.getIssueItems() != null && guard.getIssueItems().stream()
                .anyMatch(i -> "EMPTY_SHELL".equals(i.getCode()) && "opinion".equals(i.getModule())));
    }

    @Test
    void evidenceCountsAreDerivedFromDisplayedRows() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        List<Map<String, Object>> existing = new ArrayList<>();
        existing.add(row("采购合同.pdf", "合同", 4));
        existing.add(row("验收单.pdf", "验收", 4));
        List<Map<String, Object>> toCollect = new ArrayList<>();
        toCollect.add(row("发票", "待补", 7));
        results.getEvidence().setExisting(existing);
        results.getEvidence().setToCollect(toCollect);
        results.getEvidence().setExistingCount(4);
        results.getEvidence().setToCollectCount(7);

        EvidenceCountNormalizer.normalize(results.getEvidence());

        assertEquals(2, results.getEvidence().getExistingCount());
        assertEquals(1, results.getEvidence().getToCollectCount());
        assertFalse(results.getEvidence().getExisting().get(0).containsKey("existingCount"));
    }

    @Test
    void evidenceCountNormalizationAcceptsImmutableProjectionRows() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getEvidence().setExisting(List.of(Map.of(
                "name", "采购合同.pdf", "existingCount", 99)));

        EvidenceCountNormalizer.normalize(results.getEvidence());

        assertEquals(1, results.getEvidence().getExistingCount());
        assertFalse(results.getEvidence().getExisting().get(0).containsKey("existingCount"));
    }

    @Test
    void partyNameConflictCreatesPendingVerifyGate() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setPlaintiffs(List.of("苏州有限公司"));
        organize.setDefendants(List.of("合肥有限公司"));
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getEvidence().setExisting(List.of(Map.of(
                "name", "催款项目信息表（合肥某公司）苏州创科.xlsx",
                "purpose", "欠款线索")));
        CaseGuardResult guard = new CaseGuardResult();

        new PartyNameConsistencyGate(new PartyIdentityVerification()).enforce(results, organize, guard);

        assertTrue(guard.getIssueItems().stream()
                .anyMatch(i -> "PARTY_NAME_PENDING_VERIFY".equals(i.getCode())
                        && "evidence".equals(i.getModule())));
    }

    @Test
    void partyNameConflictWarnDoesNotFlipCanRunAfterResultsExist() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setPlaintiffs(List.of("苏州有限公司"));
        organize.setDefendants(List.of("合肥有限公司"));
        organize.setCanRunDownstream(true);
        organize.setReadinessCode("READY_WITH_RISK");
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getEvidence().setExisting(List.of(Map.of(
                "name", "催款项目信息表（合肥某公司）苏州创科.xlsx",
                "purpose", "欠款线索")));
        CaseGuardResult guard = new CaseGuardResult();
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sess-party")
                .organize(organize)
                .results(results)
                .build();

        new PartyNameConsistencyGate(new PartyIdentityVerification()).enforce(results, organize, guard, doc);

        assertTrue(guard.getIssueItems().stream()
                .anyMatch(i -> "PARTY_NAME_PENDING_VERIFY".equals(i.getCode())
                        && "WARN".equalsIgnoreCase(i.getSeverity())));
        assertTrue(Boolean.TRUE.equals(organize.getCanRunDownstream()),
                "成果已生成后 WARN 主体待核不得把 canRunDownstream 打成 false");
        assertEquals("READY_WITH_RISK", organize.getReadinessCode());
    }

    @Test
    void dropStaleLlmSampleCountBlockAfterPurify() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getJudgment().setSimilarCases(List.of(
                Map.of("retrievalHitId", "hit-case-1", "caseNo", "(2019)吉0191民初855号", "title", "A")));
        results.getJudgment().setSampleCount(1);
        CaseGuardResult guard = new CaseGuardResult();
        guard.getIssueItems().add(new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue(
                "EVIDENCE",
                "BLOCK",
                null,
                "P06｜样本数披露为5，但similarCases仅列4件，且本次检索命中仅2件",
                "evidence",
                "重跑"));
        guard.getIssues().add("P06｜样本数披露为5，但similarCases仅列4件，且本次检索命中仅2件");

        new GuardIssueNormalizer().dropStaleRetrievalIssues(guard, results);

        assertTrue(guard.getIssueItems().isEmpty());
        assertTrue(guard.getPassed() == null || Boolean.TRUE.equals(guard.getPassed())
                || !"BLOCKED".equals(guard.getStatus()));
    }

    private static Map<String, Object> row(String name, String purpose, int bogusCount) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("name", name);
        row.put("purpose", purpose);
        row.put("existingCount", bogusCount);
        return row;
    }
}
