package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GuardResultMergerTest {

    private final GuardResultMerger merger = new GuardResultMerger();

    @Test
    void rejectsEmptyPurifyWhenOriginalHasSubstance() {
        CaseAnalysisResults original = new CaseAnalysisResults();
        original.getOpinion().setTitle("法律意见");
        original.getOpinion().setSections(List.of(Map.of("heading", "一", "body", "分析正文")));

        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(false);
        guard.setIssues(List.of("金额可能重复"));
        CaseAnalysisResults empty = new CaseAnalysisResults();
        empty.getOpinion().setTitle(null);
        empty.getOpinion().setSections(List.of());
        empty.getLawApply().setEmptyHint(null);
        guard.setPurifiedResults(empty);

        CaseAnalysisResults merged = merger.merge(original, guard);
        assertEquals("法律意见", merged.getOpinion().getTitle());
        assertFalse(merged.getOpinion().getSections().isEmpty());
        assertTrue(guard.getIssues().stream().anyMatch(s -> s.contains("空成果")));
        assertEquals("PASSED_WITH_WARNINGS", guard.getStatus());
        assertTrue(Boolean.TRUE.equals(guard.getPassed()));
    }

    @Test
    void keepsModelBlockWhenEmptyPurifyIsRejected() {
        CaseAnalysisResults original = new CaseAnalysisResults();
        original.getOpinion().setTitle("法律意见");
        original.getOpinion().setSections(List.of(Map.of("heading", "一", "body", "分析正文")));

        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(false);
        guard.setIssues(List.of("BLOCK: 欠款金额被错误当作已锁定事实"));
        guard.setPurifiedResults(new CaseAnalysisResults());

        merger.merge(original, guard);

        assertFalse(guard.getPassed());
        assertEquals("BLOCKED", guard.getStatus());
    }

    @Test
    void treatsVerticalBarBlockPrefixAsBlocking() {
        CaseGuardResult guard = new CaseGuardResult();
        guard.setIssues(List.of("BLOCK｜P06类案引用超出本次检索命中范围"));

        new GuardIssueNormalizer().normalize(guard);
        P11GuardStatus.apply(guard);

        assertFalse(guard.getPassed());
        assertEquals("BLOCKED", guard.getStatus());
        assertEquals("BLOCK", guard.getIssueItems().get(0).getSeverity());
    }

    @Test
    void mergesNonEmptyBlocksOnly() {
        CaseAnalysisResults original = new CaseAnalysisResults();
        original.getOpinion().setSections(List.of(Map.of("heading", "原", "body", "原意见")));
        original.getEvidence().setExisting(List.of(Map.of("name", "合同", "purpose", "证明供货")));

        CaseAnalysisResults purified = new CaseAnalysisResults();
        purified.getOpinion().setSections(List.of(Map.of("heading", "改", "body", "已标注待确认")));
        // evidence 空 → 应保留原 evidence
        purified.getEvidence().setExisting(List.of());
        purified.getEvidence().setToCollect(List.of());

        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(true);
        guard.setPurifiedResults(purified);

        CaseAnalysisResults merged = merger.merge(original, guard);
        assertEquals("改", merged.getOpinion().getSections().get(0).get("heading"));
        assertEquals("合同", merged.getEvidence().getExisting().get(0).get("name"));
    }

    @Test
    void hasSubstanceDetectsOpinion() {
        CaseAnalysisResults r = new CaseAnalysisResults();
        assertFalse(GuardResultMerger.hasSubstance(r));
        r.getOpinion().setSections(List.of(Map.of("body", "x")));
        assertTrue(GuardResultMerger.hasSubstance(r));
        assertNotNull(r);
    }

    @Test
    void extendItemsCountAsSubstance() {
        CaseAnalysisResults r = new CaseAnalysisResults();
        r.getExtend().setItems(List.of(Map.of("question", "时效", "answer", "未过")));
        assertTrue(GuardResultMerger.hasSubstance(r));
    }

    @Test
    void currentProjectionRejectsEveryLlmPurifiedBlockOverride() {
        CaseAnalysisResults original = new CaseAnalysisResults();
        original.getOpinion().setIssueRevision("7");
        original.getOpinion().setSections(List.of(Map.of(
                "heading", "投影", "conclusionType", "CONDITIONAL")));
        CaseAnalysisResults llm = new CaseAnalysisResults();
        llm.getOpinion().setSections(List.of(Map.of(
                "heading", "LLM覆盖", "conclusionType", "SUPPORTIVE")));
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPurifiedResults(llm);

        CaseAnalysisResults merged = merger.merge(original, guard, true);

        assertEquals("投影", merged.getOpinion().getSections().get(0).get("heading"));
        assertEquals("CONDITIONAL", merged.getOpinion().getSections().get(0).get("conclusionType"));
        assertTrue(guard.getIssueItems().stream()
                .anyMatch(issue -> "PROJECTION_OVERRIDE_REJECTED".equals(issue.getCode())));
    }
}
