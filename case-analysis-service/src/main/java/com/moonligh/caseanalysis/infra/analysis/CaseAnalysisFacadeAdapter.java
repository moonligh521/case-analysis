package com.moonligh.caseanalysis.infra.analysis;

import com.moonligh.caseanalysis.analysis.CaseAnalysisFacade;
import com.moonligh.caseanalysis.analysis.CaseTypeProfile;
import com.moonligh.caseanalysis.analysis.InMemoryCaseAnalysisFacade;
import com.moonligh.caseanalysis.analysis.PublishedCaseResult;
import com.moonligh.caseanalysis.domain.caseanalysis.res.SessionDetailRes;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisOrchestrator;
import java.util.Optional;

/**
 * 将 JDK analysis 门面接到现有编排器。HTTP 仍走原 Controller，不改 URL。
 */
public final class CaseAnalysisFacadeAdapter implements CaseAnalysisFacade {

    private final CaseAnalysisOrchestrator orchestrator;
    private final InMemoryCaseAnalysisFacade overlay = new InMemoryCaseAnalysisFacade();

    public CaseAnalysisFacadeAdapter(CaseAnalysisOrchestrator orchestrator) {
        this.orchestrator = orchestrator;
    }

    @Override
    public CaseTypeProfile resolveProfile(String causeOfAction) {
        return CaseTypeProfile.resolve(causeOfAction);
    }

    @Override
    public void publish(PublishedCaseResult result) {
        overlay.publish(result);
    }

    @Override
    public Optional<PublishedCaseResult> publishedResult(String sessionId) {
        Optional<PublishedCaseResult> overlayed = overlay.publishedResult(sessionId);
        if (overlayed.isPresent()) {
            return overlayed;
        }
        return fromOrchestrator(sessionId);
    }

    @Override
    public int currentVersion(String sessionId) {
        return publishedResult(sessionId).map(PublishedCaseResult::version).orElse(0);
    }

    private Optional<PublishedCaseResult> fromOrchestrator(String sessionId) {
        if (orchestrator == null || sessionId == null || sessionId.isBlank()) {
            return Optional.empty();
        }
        try {
            SessionDetailRes detail = orchestrator.detail(sessionId);
            if (detail == null || detail.getResults() == null) {
                return Optional.empty();
            }
            String cause = detail.getOrganize() == null ? null : detail.getOrganize().getCauseOfAction();
            String guard = detail.getGuard() == null ? null : detail.getGuard().getStatus();
            int version = detail.getResultVersion() == null ? 0 : detail.getResultVersion();
            return Optional.of(new PublishedCaseResult(
                    sessionId,
                    version,
                    cause,
                    CaseTypeProfile.resolve(cause),
                    guard,
                    detail.getTitle()));
        } catch (RuntimeException ignored) {
            return Optional.empty();
        }
    }
}
