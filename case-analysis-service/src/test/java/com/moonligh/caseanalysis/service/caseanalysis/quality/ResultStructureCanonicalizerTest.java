package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ResultStructureCanonicalizerTest {

    @Test
    void fillsMissingOpinionProjectionKeysSoP11DoesNotBlockIncompleteRows() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        Map<String, Object> incomplete = new LinkedHashMap<>();
        incomplete.put("heading", "价款请求是否成立");
        incomplete.put("body", "现有快照不足以确定请求状态，保持待核");
        results.getOpinion().setSections(List.of(incomplete));
        results.getExtend().setItems(List.of(new LinkedHashMap<>(Map.of(
                "question", "当前争点是否仍有待核风险边界？",
                "answer", "保持未确定结论，补足待核事实后再评估",
                "action", "补足待核事实"))));

        new ResultStructureCanonicalizer().canonicalize(results);

        Map<String, Object> row = results.getOpinion().getSections().get(0);
        assertEquals("UNDETERMINED", row.get("conclusionType"));
        assertTrue(row.get("partyArguments") instanceof Map);
        assertTrue(row.get("conditions") instanceof List);

        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(true);
        new MinimumDeliverableGate(new OpinionFallback(), new ExtendFallback())
                .enforce(results, new CaseOrganizeSnapshot(), List.of(), List.of(), guard, true);
        assertTrue(
                guard.getIssueItems() == null
                        || guard.getIssueItems().stream()
                                .noneMatch(i -> "PROJECTION_FALLBACK_BLOCKED".equals(i.getCode())),
                "补齐投影键后不得再 BLOCK 不完整确定性投影");
    }

    @Test
    void derivesCountsAndRemovesDuplicateExtendQuestions() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getEvidence().setExisting(List.of(new LinkedHashMap<>(java.util.Map.of("name", "合同.pdf"))));
        results.getEvidence().setExistingCount(9);
        results.getExtend().setItems(List.of(
                new LinkedHashMap<>(java.util.Map.of("question", "待核实：验收是否完成？", "answer", "行动：核对验收单。风险：不得推定到期。", "count", 8)),
                new LinkedHashMap<>(java.util.Map.of("question", "待核实：验收是否完成？", "answer", "行动：核对验收单。风险：不得推定到期。"))));

        new ResultStructureCanonicalizer().canonicalize(results);

        assertEquals(1, results.getEvidence().getExistingCount());
        assertEquals(1, results.getExtend().getItems().size());
        assertEquals(1, results.getExtend().getItems().get(0).get("itemNo"));
    }

    @Test
    void dedupesExtendItemsByFocusAndNormalizedQuestion() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getExtend().setItems(List.of(
                new LinkedHashMap<>(Map.of("focusId", "3.4", "question", "待核实：验收是否完成？", "answer", "核验收单")),
                new LinkedHashMap<>(Map.of("phaseId", "3.4", "question", "待核实：验收是否完成", "answer", "核验收单")),
                new LinkedHashMap<>(Map.of("focusId", "3.1", "question", "待核实：验收是否完成？", "answer", "核验收单"))));
        new ResultStructureCanonicalizer().canonicalize(results);
        assertEquals(2, results.getExtend().getItems().size());
        assertEquals(2, results.getExtend().getQuestions().size());
    }

    @Test
    void preservesProjectionQuestionAnswerActionAndCanonicalMetadata() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getExtend().setIssueRevision("7");
        results.getExtend().setItems(List.of(new LinkedHashMap<>(Map.of(
                "question", "下一步如何核验验收？",
                "answer", "待进一步核实并执行调取验收记录，不形成新结论。",
                "action", "调取验收记录",
                "canonicalIds", List.of("issue-1"),
                "sessionId", "s",
                "issueRevision", "7"))));

        new ResultStructureCanonicalizer().canonicalize(results);

        assertEquals(1, results.getExtend().getItems().size());
        assertEquals("调取验收记录", results.getExtend().getItems().get(0).get("action"));
        assertEquals(List.of("issue-1"), results.getExtend().getItems().get(0).get("canonicalIds"));
        assertEquals("待进一步核实并执行调取验收记录，不形成新结论。",
                results.getExtend().getItems().get(0).get("answer"));
    }

    @Test
    void keepsSameQuestionAcrossIssuesButDedupesWithinOneIssue() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        Map<String, Object> issue1 = new LinkedHashMap<>(Map.of(
                "issueId", "issue-1", "question", "验收是否完成？", "answer", "待核", "action", "核验"));
        Map<String, Object> issue1Duplicate = new LinkedHashMap<>(issue1);
        Map<String, Object> issue2 = new LinkedHashMap<>(Map.of(
                "issueId", "issue-2", "question", "验收是否完成？", "answer", "待核", "action", "核验"));
        results.getExtend().setItems(List.of(issue1, issue1Duplicate, issue2));

        new ResultStructureCanonicalizer().canonicalize(results);

        assertEquals(2, results.getExtend().getItems().size());
        assertEquals(List.of("issue-1", "issue-2"), results.getExtend().getItems().stream()
                .map(row -> String.valueOf(row.get("issueId"))).toList());
    }

    @Test
    void gateFillsMissingOpinionKeysEvenWithoutPriorCanonicalize() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        Map<String, Object> incomplete = new LinkedHashMap<>();
        incomplete.put("heading", "价款请求是否成立");
        incomplete.put("body", "现有快照不足以确定请求状态，保持待核");
        results.getOpinion().setSections(List.of(incomplete));
        Map<String, Object> extend = new LinkedHashMap<>();
        extend.put("question", "当前争点是否仍有待核风险边界？");
        extend.put("answer", "保持未确定结论，补足待核事实后再评估");
        results.getExtend().setItems(List.of(extend));
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(true);
        new MinimumDeliverableGate(new OpinionFallback(), new ExtendFallback())
                .enforce(results, new CaseOrganizeSnapshot(), List.of(), List.of(), guard, true);
        assertTrue(guard.getIssueItems() == null
                || guard.getIssueItems().stream()
                        .noneMatch(i -> "PROJECTION_FALLBACK_BLOCKED".equals(i.getCode())));
        assertEquals("UNDETERMINED", results.getOpinion().getSections().get(0).get("conclusionType"));
        assertTrue(results.getOpinion().getSections().get(0).get("partyArguments") instanceof Map);
        assertTrue(String.valueOf(results.getExtend().getItems().get(0).get("action")).contains("待进一步"));
    }
}
