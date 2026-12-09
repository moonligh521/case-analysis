package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ToolEvidenceConsistencyGateTest {

    @Test
    void rejectsSourceIdThatWasNotActuallyReturnedByATool() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setNodeRuns(List.of(NodeRunRecord.builder().meta(Map.of("toolEvidence", List.of(
                Map.of("toolType", "RAG", "sourceId", "statute:108")))).build()));
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getLawApply().setSourceIds(List.of("case:invented"));
        CaseGuardResult guard = new CaseGuardResult();

        new ToolEvidenceConsistencyGate(new ObjectMapper()).enforce(doc, results, guard);

        assertTrue(guard.getIssueItems().stream().anyMatch(i -> "TOOL_TRACE_MISMATCH".equals(i.getCode())));
    }

    @Test
    void warnsWhenActualEvidenceWasNotReferenced() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setNodeRuns(List.of(NodeRunRecord.builder().meta(Map.of("toolEvidence", List.of(
                Map.of("toolType", "MCP", "sourceId", "case:2026-1")))).build()));
        CaseGuardResult guard = new CaseGuardResult();

        new ToolEvidenceConsistencyGate(new ObjectMapper()).enforce(doc, new CaseAnalysisResults(), guard);

        assertTrue(guard.getIssueItems().stream().anyMatch(i -> "TOOL_EVIDENCE_UNREFERENCED".equals(i.getCode())));
    }

    @Test
    void rejectsAClaimedSkillWhenNoSkillWasActuallyCalled() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getOpinion().setTitle("已使用 Skill 核对证据后形成意见");
        CaseGuardResult guard = new CaseGuardResult();

        new ToolEvidenceConsistencyGate(new ObjectMapper())
                .enforce(new CaseAnalysisSessionDocument(), results, guard);

        assertTrue(guard.getIssueItems().stream().anyMatch(i -> "TOOL_TRACE_MISMATCH".equals(i.getCode())));
    }
}
