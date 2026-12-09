package com.moonligh.caseanalysis.service.caseanalysis;

import static org.assertj.core.api.Assertions.assertThat;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeQualityStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.slo.AnalysisRunBudget;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CaseAnalysisNodeRunSupportBudgetTest {

    @Test
    void bindBudgetAndRecordQualityAndBlock() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        String runId = CaseAnalysisNodeRunSupport.start(doc, "ORGANIZE", "P03", null);
        AnalysisRunBudget budget = AnalysisRunBudget.start("budget-test");

        CaseAnalysisNodeRunSupport.bindBudget(doc, runId, budget);
        NodeRunRecord run = find(doc, runId);
        assertThat(run.getBudgetMs()).isBetween(AnalysisRunBudget.TOTAL_MS - 5_000L, AnalysisRunBudget.TOTAL_MS);
        assertThat(run.getDeadlineStatus()).isEqualTo("NORMAL");
        assertThat(run.getMeta()).containsKeys("budgetMs", "deadlineStatus", "analysisStartedAtMs");

        CaseAnalysisNodeRunSupport.recordContextMetrics(doc, runId, 12, 8, List.of(Map.of("id", "f1")));
        assertThat(run.getCandidateFacts()).isEqualTo(12);
        assertThat(run.getIncludedFacts()).isEqualTo(8);
        assertThat(run.getMeta()).containsEntry("candidateFacts", 12);

        NodeQualityReport report = NodeQualityReport.builder()
                .nodeCode("P03")
                .score(90)
                .status(NodeQualityStatus.PASSED)
                .build();
        CaseAnalysisNodeRunSupport.recordQuality(doc, runId, report);
        assertThat(run.getQualityScore()).isEqualTo(90);
        assertThat(run.getQualityStatus()).isEqualTo("PASSED");
        assertThat(run.getMeta()).containsKey("quality");

        CaseAnalysisNodeRunSupport.block(doc, runId, "BLOCKED_QUALITY", "quality failed");
        assertThat(run.getStatus()).isEqualTo("BLOCKED");
        assertThat(run.getErrorCode()).isEqualTo("BLOCKED_QUALITY");
        assertThat(run.getMeta()).containsEntry("blocked", true);
    }

    private static NodeRunRecord find(CaseAnalysisSessionDocument doc, String runId) {
        return doc.getNodeRuns().stream()
                .filter(r -> runId.equals(r.getRunId()))
                .findFirst()
                .orElseThrow();
    }
}
