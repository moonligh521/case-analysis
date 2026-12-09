package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.assertj.core.api.Assertions.assertThat;

import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.InMemoryCaseAnalysisQualityReportRepository;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisNodeRunSupport;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NodeQualityEvaluationServiceTest {

    private InMemoryCaseAnalysisQualityReportRepository repository;
    private NodeQualityEvaluatorRegistry registry;

    @BeforeEach
    void setUp() {
        repository = new InMemoryCaseAnalysisQualityReportRepository();
        registry = new NodeQualityEvaluatorRegistry(List.of(
                new OcrArtifactQualityEvaluator(),
                new FactSourceCoverageQualityEvaluator(),
                new P03QualityEvaluator(),
                new P04QualityEvaluator(),
                new P05QualityEvaluator(),
                new P06QualityEvaluator(),
                new P07QualityEvaluator(),
                new P08QualityEvaluator(),
                new P09QualityEvaluator(),
                new P10QualityEvaluator(),
                new P11QualityEvaluator()));
    }

    @Test
    void observeDoesNotBlockOnQualityFail() {
        QualityEnforcementProperties props = new QualityEnforcementProperties();
        props.setEnforcementMode(QualityEnforcementMode.OBSERVE);
        NodeQualityEvaluationService service =
                new NodeQualityEvaluationService(registry, repository, props);

        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        String stepRunId = CaseAnalysisNodeRunSupport.start(doc, "ORGANIZE", "P03", null);
        NodeQualityContext ctx = failingP03Context(doc, stepRunId);

        NodeQualityReport report = service.evaluateAndPersist(ctx);
        assertThat(report.passed()).isFalse();
        NodeRunRecord run = find(doc, stepRunId);
        assertThat(run.getQualityScore()).isEqualTo(report.getScore());
        assertThat(run.getStatus()).isNotEqualTo("FAILED");
        assertThat(run.getErrorCode()).isNull();
        assertThat(repository.findByStepRunId(stepRunId)).isPresent();
    }

    @Test
    void blockSetsBlockedQualityOnFail() {
        QualityEnforcementProperties props = new QualityEnforcementProperties();
        props.setEnforcementMode(QualityEnforcementMode.BLOCK);
        NodeQualityEvaluationService service =
                new NodeQualityEvaluationService(registry, repository, props);

        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        String stepRunId = CaseAnalysisNodeRunSupport.start(doc, "ORGANIZE", "P03", null);
        NodeQualityContext ctx = failingP03Context(doc, stepRunId);

        NodeQualityReport report = service.evaluateAndPersist(ctx);
        assertThat(report.passed()).isFalse();
        NodeRunRecord run = find(doc, stepRunId);
        assertThat(run.getStatus()).isEqualTo("BLOCKED");
        assertThat(run.getErrorCode()).isEqualTo("BLOCKED_QUALITY");
        assertThat(run.getMeta()).containsEntry("blocked", true);
    }

    private static NodeQualityContext failingP03Context(CaseAnalysisSessionDocument doc, String stepRunId) {
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase("1");
        phase.setConditionStatus("UNPROVEN");
        return NodeQualityContext.builder()
                .nodeCode("P03")
                .doc(doc)
                .stepRunId(stepRunId)
                .runId("run-1")
                .degraded(true)
                .paymentPhases(List.of(phase))
                .hasBreachFact(false)
                .build();
    }

    private static NodeRunRecord find(CaseAnalysisSessionDocument doc, String runId) {
        return doc.getNodeRuns().stream()
                .filter(r -> runId.equals(r.getRunId()))
                .findFirst()
                .orElseThrow();
    }
}
