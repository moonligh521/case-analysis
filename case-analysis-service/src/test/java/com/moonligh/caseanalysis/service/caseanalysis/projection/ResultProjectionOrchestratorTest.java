package com.moonligh.caseanalysis.service.caseanalysis.projection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class ResultProjectionOrchestratorTest {

    @Test
    void computesEvidenceMatrixOnceForAllTabs() {
        AtomicInteger calls = new AtomicInteger();
        EvidenceMatrixProjector matrix = new EvidenceMatrixProjector() {
            @Override
            public List<com.moonligh.caseanalysis.domain.caseanalysis.ledger.EvidenceMatrixRow> project(
                    IssueConclusionProjectionContext context) {
                calls.incrementAndGet();
                return super.project(context);
            }
        };
        var orchestrator = new ResultProjectionOrchestrator(matrix, List.of(
                new JudgmentConclusionProjector(),
                new LawApplicationProjector(),
                new OpinionConclusionProjector(),
                new P09EvidenceMatrixProjector(),
                new ExtensionQuestionProjector()));
        CaseAnalysisContext pipeline = new CaseAnalysisContext();
        pipeline.setDoc(EvidenceMatrixProjectorTest.document());

        orchestrator.projectAll(pipeline);

        assertEquals(1, calls.get());
    }

    @Test
    void failedTabWritesExplicitMarkerWithoutMarkingProjectionRevisionSuccessful() {
        ResultTabProjector failing = new ResultTabProjector() {
            @Override
            public ResultProjectionTab tab() {
                return ResultProjectionTab.P06;
            }

            @Override
            public void project(IssueConclusionProjectionContext context, CaseAnalysisResults results) {
                throw new IllegalStateException("boom");
            }
        };
        var doc = EvidenceMatrixProjectorTest.document();
        CaseAnalysisContext pipeline = new CaseAnalysisContext();
        pipeline.setDoc(doc);
        var orchestrator =
                new ResultProjectionOrchestrator(new EvidenceMatrixProjector(), List.of(failing));

        assertThrows(
                IllegalStateException.class,
                () -> orchestrator.projectTab(pipeline, ResultProjectionTab.P06));

        assertEquals("FAILED", doc.getResultProjectionFailures().get("P06"));
        assertTrue(doc.getResultProjectionRevision() == null);
    }

    @Test
    void budgetSkipMarksEveryTabSkippedAndNonPublishable() {
        var doc = EvidenceMatrixProjectorTest.document();
        doc.setResultProjectionRevision("7");
        CaseAnalysisContext pipeline = new CaseAnalysisContext();
        pipeline.setDoc(doc);
        var orchestrator = new ResultProjectionOrchestrator();

        for (ResultProjectionTab tab : ResultProjectionTab.values()) {
            orchestrator.markSkipped(pipeline, tab, "RESULT_STAGE_BUDGET");
        }

        assertEquals(5, doc.getResultProjectionFailures().size());
        assertTrue(doc.getResultProjectionFailures().values().stream().allMatch("SKIPPED"::equals));
        assertEquals(5, pipeline.getTabFailures().size());
        assertTrue(doc.getResultProjectionRevision() == null);
    }
}
