package com.moonligh.caseanalysis.service.caseanalysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.AnalysisDeadlineStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeQualityStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import com.moonligh.caseanalysis.service.caseanalysis.quality.QualityEnforcementMode;
import com.moonligh.caseanalysis.service.caseanalysis.quality.QualityEnforcementProperties;
import com.moonligh.caseanalysis.service.caseanalysis.quality.QualitySloBridge;
import com.moonligh.caseanalysis.service.caseanalysis.slo.AnalysisRunBudget;
import com.moonligh.caseanalysis.service.caseanalysis.slo.AnalysisRunBudgetFactory;
import org.junit.jupiter.api.Test;

/**
 * Commit G：编排质量 SLO 接线（无 LLM）——预算自 P02 起、OBSERVE 不阻断、TIMEOUT 标记。
 */
class OrchestratorQualitySloTest {

    @Test
    void budgetStartsAfterP02AndExcludesP01Clock() {
        AnalysisRunBudgetFactory factory = new AnalysisRunBudgetFactory();
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("sess-p02");

        // P01 阶段不得启动预算
        assertThat(factory.find("sess-p02")).isEmpty();
        assertThat(doc.getAnalysisBudgetStartedAtMs()).isNull();

        long before = System.currentTimeMillis();
        AnalysisRunBudget budget = QualitySloBridge.startBudgetAfterP02(factory, doc);
        long after = System.currentTimeMillis();

        assertThat(budget).isNotNull();
        assertThat(budget.startedAtMs()).isBetween(before, after);
        assertThat(doc.getAnalysisBudgetStartedAtMs()).isEqualTo(budget.startedAtMs());
        assertThat(factory.find("sess-p02")).contains(budget);

        // startIfAbsent 幂等，不重置墙钟
        AnalysisRunBudget again = QualitySloBridge.startBudgetAfterP02(factory, doc);
        assertThat(again.startedAtMs()).isEqualTo(budget.startedAtMs());
    }

    @Test
    void observeModeContinuesAfterP03DegradedQuality() {
        QualityEnforcementProperties props = new QualityEnforcementProperties();
        props.setEnforcementMode(QualityEnforcementMode.OBSERVE);

        NodeQualityReport failed = NodeQualityReport.builder()
                .nodeCode("P03")
                .score(70)
                .status(NodeQualityStatus.FAILED)
                .build();

        // OBSERVE：不抛
        QualitySloBridge.requireQuality(props, failed, "P03");

        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        String runId = CaseAnalysisNodeRunSupport.start(doc, "ORGANIZE", "P03", null);
        CaseAnalysisNodeRunSupport.recordQuality(doc, runId, failed);
        // 编排层 requireLatest 在 OBSERVE 下同样放行
        QualitySloBridge.requireLatestNodeQuality(props, doc, "P03");
    }

    @Test
    void blockModeAbortsOnP03QualityFail() {
        QualityEnforcementProperties props = new QualityEnforcementProperties();
        props.setEnforcementMode(QualityEnforcementMode.BLOCK);

        NodeQualityReport failed = NodeQualityReport.builder()
                .nodeCode("P03")
                .score(70)
                .status(NodeQualityStatus.FAILED)
                .build();

        assertThatThrownBy(() -> QualitySloBridge.requireQuality(props, failed, "P03"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(QualitySloBridge.BLOCKED_QUALITY);

        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        String runId = CaseAnalysisNodeRunSupport.start(doc, "ORGANIZE", "P03", null);
        CaseAnalysisNodeRunSupport.recordQuality(doc, runId, failed);
        assertThatThrownBy(() -> QualitySloBridge.requireLatestNodeQuality(props, doc, "P03"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("P03");
    }

    @Test
    void prerequisitePolicyUsesEnforcementModeForMissingQualityReport() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setOrganize(new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot());
        doc.setNodeRuns(java.util.List.of(NodeRunRecord.builder()
                .promptNode("P03")
                .status("SUCCEEDED")
                .build()));
        QualityEnforcementProperties observe = new QualityEnforcementProperties();
        observe.setEnforcementMode(QualityEnforcementMode.OBSERVE);
        QualityEnforcementProperties block = new QualityEnforcementProperties();
        block.setEnforcementMode(QualityEnforcementMode.BLOCK);

        assertThat(CaseAnalysisPrerequisitePolicy.p03Ready(doc, observe)).isTrue();
        assertThat(CaseAnalysisPrerequisitePolicy.p03Ready(doc, block)).isFalse();
    }

    @Test
    void blockModeDoesNotReuseOlderPassedQualityWhenLatestReportMissing() {
        QualityEnforcementProperties block = new QualityEnforcementProperties();
        block.setEnforcementMode(QualityEnforcementMode.BLOCK);
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setNodeRuns(java.util.List.of(
                NodeRunRecord.builder()
                        .promptNode("P03")
                        .status("SUCCEEDED")
                        .qualityStatus("PASSED")
                        .build(),
                NodeRunRecord.builder()
                        .promptNode("P03")
                        .status("SUCCEEDED")
                        .build()));

        assertThatThrownBy(() -> QualitySloBridge.requireLatestNodeQuality(block, doc, "P03"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MISSING_QUALITY_REPORT");
    }

    @Test
    void timeoutMarksBlockedAndNotPublishable() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("sess-timeout");
        long started = System.currentTimeMillis() - AnalysisRunBudget.TOTAL_MS - 1_000L;
        AnalysisRunBudget budget = new AnalysisRunBudget("sess-timeout", started);
        assertThat(budget.status()).isEqualTo(AnalysisDeadlineStatus.TIMEOUT_300S);

        QualitySloBridge.applyTimeoutIfNeeded(doc, budget);
        assertThat(doc.getBlockedCode()).isEqualTo(QualitySloBridge.BLOCKED_TIMEOUT);
        assertThat(doc.getPublishable()).isFalse();
    }

    @Test
    void contextBindsBudgetForResultHandlers() {
        AnalysisRunBudgetFactory factory = new AnalysisRunBudgetFactory();
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("sess-bind");
        AnalysisRunBudget budget = QualitySloBridge.startBudgetAfterP02(factory, doc);

        CaseAnalysisContext ctx = new CaseAnalysisContext();
        ctx.setDoc(doc);
        ctx.setSessionId(doc.getSessionId());
        QualitySloBridge.bindToContext(ctx, budget, null);
        assertThat(ctx.getAnalysisRunBudget()).isSameAs(budget);

        String stepRunId = CaseAnalysisNodeRunSupport.start(doc, "RESULTS", "P08", null);
        QualitySloBridge.bindToContext(ctx, budget, stepRunId);
        NodeRunRecord run = doc.getNodeRuns().stream()
                .filter(r -> stepRunId.equals(r.getRunId()))
                .findFirst()
                .orElseThrow();
        assertThat(run.getDeadlineStatus()).isEqualTo(AnalysisDeadlineStatus.NORMAL.name());
        assertThat(run.getBudgetMs()).isNotNull();
    }

    @Test
    void p05NoDataStyleEmptyClosuresCanPassEvaluatorThreshold() {
        // 空闭环列表给结构分；合法空结果（NO_*）在有状态时也可达 >=85（见 P05QualityEvaluator）
        var evaluator = new com.moonligh.caseanalysis.service.caseanalysis.quality.P05QualityEvaluator();
        NodeQualityReport empty = evaluator.evaluate(
                com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext.builder()
                        .nodeCode("P05")
                        .retrievalClosureStatuses(java.util.List.of())
                        .hasUnverifiedCitation(false)
                        .structuralIncomplete(false)
                        .build());
        assertThat(empty.getScore()).isGreaterThanOrEqualTo(85);
        assertThat(empty.passed()).isTrue();

        NodeQualityReport noData = evaluator.evaluate(
                com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext.builder()
                        .nodeCode("P05")
                        .retrievalClosureStatuses(java.util.List.of("NO_CITABLE_LAW", "NO_ANALOGOUS_CASE"))
                        .hasUnverifiedCitation(false)
                        .structuralIncomplete(false)
                        .build());
        assertThat(noData.getScore()).isGreaterThanOrEqualTo(85);
        assertThat(noData.passed()).isTrue();
    }
}
