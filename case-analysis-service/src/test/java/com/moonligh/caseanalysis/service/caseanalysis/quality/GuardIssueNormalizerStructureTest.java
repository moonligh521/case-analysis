package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GuardIssueNormalizerStructureTest {

    @Test
    void convertsStaleCountBlockToWarningAfterCanonicalization() {
        CaseGuardResult guard = new CaseGuardResult();
        guard.setIssues(new ArrayList<>(List.of("P09｜证据清单计数与列表长度不一致；已按现有列表重建计数")));
        CaseGuardIssue issue = new CaseGuardIssue("EVIDENCE", "BLOCK", null,
                "P09｜证据清单计数与列表长度不一致；已按现有列表重建计数");
        guard.setIssueItems(new ArrayList<>(List.of(issue)));

        new GuardIssueNormalizer().dropStaleStructureCountIssues(guard, new CaseAnalysisResults());

        assertTrue(guard.getIssueItems().isEmpty());
        assertTrue(guard.getIssues() == null || guard.getIssues().stream()
                .noneMatch(m -> m != null && m.contains("计数已按最终数组重建")));
    }

    @Test
    void dropsRebuiltCountWarningsWhenListsAreCanonical() {
        CaseGuardResult guard = new CaseGuardResult();
        CaseGuardIssue issue = new CaseGuardIssue(
                "EVIDENCE_COUNT_REBUILT", "WARN", null,
                "P09｜evidence.toCollectCount=7 与 toCollect 列表4项不一致");
        guard.setIssueItems(new ArrayList<>(List.of(issue)));
        guard.setIssues(new ArrayList<>(List.of(issue.getMessage())));
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getEvidence().setToCollect(List.of(
                new LinkedHashMap<>(Map.of("name", "a")),
                new LinkedHashMap<>(Map.of("name", "b")),
                new LinkedHashMap<>(Map.of("name", "c")),
                new LinkedHashMap<>(Map.of("name", "d"))));
        results.getEvidence().setToCollectCount(4);

        new GuardIssueNormalizer().dropStaleStructureCountIssues(guard, results);

        assertTrue(guard.getIssueItems().stream().noneMatch(i ->
                "EVIDENCE_COUNT_REBUILT".equals(i.getCode())
                        || (i.getMessage() != null && i.getMessage().contains("toCollectCount=7"))));
        assertTrue(guard.getIssueItems().isEmpty());
        assertTrue(guard.getIssues() == null || guard.getIssues().stream()
                .noneMatch(m -> m != null && m.contains("计数已按最终数组重建")));
    }

    @Test
    void dropsStaleCaseSourcePatchAfterFinalHitGrounding() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getJudgment().setSimilarCases(List.of(
                new LinkedHashMap<>(Map.of("retrievalHitId", "case-hit-1", "caseNo", "(2024)沪01民初1号"))));
        results.getJudgment().setSampleCount(1);
        results.getLawApply().setCases(List.of(
                new LinkedHashMap<>(Map.of("retrievalHitId", "case-hit-1", "caseNo", "(2024)沪01民初1号"))));

        String message = "PATCH: CASE_SOURCE_MISMATCH｜P06/P07｜类案未在当前检索命中 CASE 中";
        CaseGuardIssue issue = new CaseGuardIssue("EVIDENCE", "PATCH", null, message);
        CaseGuardResult guard = new CaseGuardResult();
        guard.setIssueItems(new ArrayList<>(List.of(issue)));
        guard.setIssues(new ArrayList<>(List.of(message)));

        new GuardIssueNormalizer().dropStaleRetrievalIssues(guard, results);

        assertTrue(guard.getIssueItems().isEmpty());
        assertTrue(guard.getIssues().isEmpty());
        assertEquals("PASSED", guard.getStatus());
    }

    @Test
    void dropsCaseSourceGhostButKeepsStatuteDegradeAndRealPending() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getJudgment().setSimilarCases(List.of(
                new LinkedHashMap<>(Map.of("retrievalHitId", "hit-case-0", "caseNo", "(2023)沪0114民初8165号")),
                new LinkedHashMap<>(Map.of("retrievalHitId", "hit-case-1", "caseNo", "(2024)沪0115民初49460号"))));
        results.getJudgment().setSampleCount(8);
        results.getLawApply().setCases(List.of(
                new LinkedHashMap<>(Map.of("retrievalHitId", "hit-case-2", "caseNo", "(2025)川14民终538号")),
                new LinkedHashMap<>(Map.of("retrievalHitId", "hit-case-3", "caseNo", "(2023)粤0784民初5257号"))));
        results.getLawApply().setStatutes(List.of());

        String caseSource = "PATCH: CASE_SOURCE_MISMATCH｜P06/P07｜judgment.similarCases 与 lawApply.cases 包含 "
                + "(2025)川14民终538号、(2023)粤0784民初5257号，未在当前检索命中 CASE 中；"
                + "证据缺口：当前可验证案例仅 (2023)沪0114民初8165号、(2024)沪0115民初49460号；"
                + "定向修复：剥离未命中案例，将样本数调整为可验证2，或重新检索补充。";
        String article = "PATCH: ARTICLE_UNRESOLVED｜P07｜检索命中法规未返回具体条文，lawApply.statutes 为空";
        String fact = "WARN: FACT_INCOMPLETE｜P08/P09｜验收、项目方回款、发票仍待补";
        String party = "主体名称待核：材料/成果出现「苏州创科」";
        CaseGuardResult guard = new CaseGuardResult();
        guard.setIssueItems(new ArrayList<>(List.of(
                new CaseGuardIssue("EVIDENCE", "PATCH", null, caseSource),
                new CaseGuardIssue("CITATION", "PATCH", null, article),
                new CaseGuardIssue("CITATION_UNRESOLVED", "BLOCK", "lawApply", "存在未绑定本次检索 hitId 或具体条文的法规/案例，已剔除"),
                new CaseGuardIssue("EVIDENCE", "WARN", null, fact),
                new CaseGuardIssue("PARTY_NAME_PENDING_VERIFY", "WARN", "organize.parties", party))));
        guard.setIssues(new ArrayList<>(List.of(caseSource, article, fact, party)));

        new GuardIssueNormalizer().dropStaleRetrievalIssues(guard, results);

        assertTrue(guard.getIssueItems().stream().noneMatch(i ->
                i.getMessage() != null && i.getMessage().contains("CASE_SOURCE_MISMATCH")));
        assertTrue(guard.getIssues() == null || guard.getIssues().stream().noneMatch(m ->
                m != null && m.contains("CASE_SOURCE_MISMATCH")));
        assertTrue(guard.getIssueItems().stream().anyMatch(i ->
                i.getMessage() != null && i.getMessage().contains("ARTICLE_UNRESOLVED")));
        assertTrue(guard.getIssueItems().stream().anyMatch(i ->
                "CITATION_UNRESOLVED".equals(i.getCode()) && "BLOCK".equalsIgnoreCase(i.getSeverity())));
        assertTrue(guard.getIssueItems().stream().anyMatch(i ->
                i.getMessage() != null && i.getMessage().contains("FACT_INCOMPLETE")));
        assertTrue(guard.getIssueItems().stream().anyMatch(i ->
                "PARTY_NAME_PENDING_VERIFY".equals(i.getCode())));
    }

    @Test
    void dropsCountIssueWhenP11EmbedsItsCodeOnlyInMessage() {
        String message = "WARN｜EVIDENCE_COUNT_REBUILT｜P09｜列表计数与当前数组长度不一致";
        CaseGuardResult guard = new CaseGuardResult();
        guard.setIssueItems(new ArrayList<>(List.of(new CaseGuardIssue("EVIDENCE", "WARN", null, message))));
        guard.setIssues(new ArrayList<>(List.of(message)));

        new GuardIssueNormalizer().dropStaleStructureCountIssues(guard, new CaseAnalysisResults());

        assertTrue(guard.getIssueItems().isEmpty());
        assertTrue(guard.getIssues().isEmpty());
    }

    @Test
    void derivesIssuesFromIssueItemsAndIgnoresStrayIssueStrings() {
        CaseGuardResult guard = new CaseGuardResult();
        CaseGuardIssue item = new CaseGuardIssue(
                "ARTICLE_UNRESOLVED", "BLOCK", "lawApply", "法规未精确取条");
        item.setModule("P07");
        item.setReRunHint("重跑法律适用");
        guard.setIssueItems(new ArrayList<>(List.of(item)));
        guard.setIssues(new ArrayList<>(List.of("这段自由文本不应成为第二事实源")));

        new GuardIssueNormalizer().normalize(guard);

        assertEquals(1, guard.getIssueItems().size());
        assertEquals(List.of("法规未精确取条"), guard.getIssues());
        assertEquals("P07", guard.getIssueItems().get(0).getModule());
        assertEquals("重跑法律适用", guard.getIssueItems().get(0).getReRunHint());
    }
}
