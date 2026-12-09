package com.moonligh.caseanalysis.service.caseanalysis.projection;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** Coordinates authoritative P06-P10 projections from one validated P05 snapshot. */
@Component
public class ResultProjectionOrchestrator {
    private final EvidenceMatrixProjector evidenceMatrixProjector;
    private final Map<ResultProjectionTab, ResultTabProjector> projectors;

    public ResultProjectionOrchestrator() {
        this(
                new EvidenceMatrixProjector(),
                List.of(
                        new JudgmentConclusionProjector(),
                        new LawApplicationProjector(),
                        new OpinionConclusionProjector(),
                        new P09EvidenceMatrixProjector(),
                        new ExtensionQuestionProjector()));
    }

    @Autowired
    public ResultProjectionOrchestrator(
            EvidenceMatrixProjector evidenceMatrixProjector, List<ResultTabProjector> projectors) {
        this.evidenceMatrixProjector = evidenceMatrixProjector;
        this.projectors = new EnumMap<>(ResultProjectionTab.class);
        for (ResultTabProjector projector : projectors) this.projectors.put(projector.tab(), projector);
    }

    public void projectAll(CaseAnalysisContext pipeline) {
        requirePipeline(pipeline);
        synchronized (pipeline.getDoc()) {
            pipeline.getDoc().setResultProjectionRevision(null);
            pipeline.getDoc().setResultProjectionFailures(new java.util.LinkedHashMap<>());
            pipeline.getDoc().setResultProjectionCompletedTabs(new java.util.LinkedHashSet<>());
        }
        IssueConclusionProjectionContext context = preparedContext(pipeline);
        for (ResultProjectionTab tab : ResultProjectionTab.values()) projectPrepared(pipeline, context, tab);
    }

    public void projectTab(CaseAnalysisContext pipeline, ResultProjectionTab tab) {
        requirePipeline(pipeline);
        projectPrepared(pipeline, preparedContext(pipeline), tab);
    }

    private IssueConclusionProjectionContext preparedContext(CaseAnalysisContext pipeline) {
        IssueConclusionProjectionContext context = IssueConclusionProjectionContext.from(pipeline.getDoc());
        List<com.moonligh.caseanalysis.domain.caseanalysis.ledger.EvidenceMatrixRow> matrix;
        synchronized (pipeline.getDoc()) {
            matrix = pipeline.getDoc().getEvidenceMatrix();
            boolean current = matrix != null
                    && matrix.size() == context.getPropositions().size()
                    && matrix.stream().allMatch(row -> row != null
                            && context.getIssueRevision().equals(row.getRevision()));
            if (!current) {
                matrix = evidenceMatrixProjector.project(context);
                pipeline.getDoc().setEvidenceMatrix(matrix);
            }
        }
        context.setEvidenceMatrix(matrix);
        return context;
    }

    private void projectPrepared(
            CaseAnalysisContext pipeline,
            IssueConclusionProjectionContext context,
            ResultProjectionTab tab) {
        CaseAnalysisResults results = pipeline.getResults();
        if (results == null) {
            results = new CaseAnalysisResults();
            pipeline.setResults(results);
        }
        ResultTabProjector projector = projectors.get(tab);
        if (projector == null) {
            recordFailure(pipeline, tab, "missing deterministic projector");
            throw new IllegalStateException("TAB_FAILED: no deterministic projector for " + tab);
        }
        try {
            synchronized (results) {
                projector.project(context, results);
                new com.moonligh.caseanalysis.service.caseanalysis.quality.UnprovenPaymentAssertionSanitizer()
                        .sanitize(results, pipeline.getDoc() == null ? null : pipeline.getDoc().getOrganize());
            }
            synchronized (pipeline.getDoc()) {
                pipeline.getDoc().getResultProjectionFailures().remove(tab.name());
                pipeline.getDoc().getResultProjectionCompletedTabs().add(tab.name());
                if (pipeline.getDoc().getResultProjectionCompletedTabs().containsAll(
                        java.util.Arrays.stream(ResultProjectionTab.values()).map(Enum::name).toList())
                        && pipeline.getDoc().getResultProjectionFailures().isEmpty()) {
                    pipeline.getDoc().setResultProjectionRevision(context.getIssueRevision());
                }
            }
        } catch (RuntimeException failure) {
            recordFailure(pipeline, tab, failure.getMessage());
            throw failure;
        }
    }

    public void markSkipped(CaseAnalysisContext pipeline, ResultProjectionTab tab, String reason) {
        requirePipeline(pipeline);
        recordFailure(pipeline, tab, "SKIPPED: " + reason);
        synchronized (pipeline.getDoc()) {
            pipeline.getDoc().getResultProjectionFailures().put(tab.name(), "SKIPPED");
        }
    }

    private static void recordFailure(CaseAnalysisContext pipeline, ResultProjectionTab tab, String reason) {
        synchronized (pipeline.getDoc()) {
            pipeline.getDoc().setResultProjectionRevision(null);
            pipeline.getDoc().getResultProjectionCompletedTabs().remove(tab.name());
            pipeline.getDoc().getResultProjectionFailures().put(tab.name(), "FAILED");
        }
        pipeline.getTabFailures().put(tabKey(tab), reason == null ? "projection failed" : reason);
    }

    private static void requirePipeline(CaseAnalysisContext pipeline) {
        if (pipeline == null || pipeline.getDoc() == null) {
            throw new IllegalStateException("P05_NOT_READY: result projection has no session");
        }
    }

    private static String tabKey(ResultProjectionTab tab) {
        return switch (tab) {
            case P06 -> "judgment";
            case P07 -> "lawApply";
            case P08 -> "opinion";
            case P09 -> "evidence";
            case P10 -> "extend";
        };
    }
}
