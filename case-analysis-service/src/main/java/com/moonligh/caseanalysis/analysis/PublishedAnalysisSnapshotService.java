package com.moonligh.caseanalysis.analysis;

import java.util.Objects;
import java.util.Optional;

/**
 * 给文书的只读发布快照入口。按 tenant/matter/session/version 隔离；未发布或阻断不返回。
 */
public final class PublishedAnalysisSnapshotService {

    private final CaseAnalysisFacade facade;

    public PublishedAnalysisSnapshotService(CaseAnalysisFacade facade) {
        this.facade = Objects.requireNonNull(facade, "facade");
    }

    public Optional<PublishedCaseResult> loadPublished(
            String tenantId, String matterId, String sessionId, Integer version) {
        if (sessionId == null || sessionId.isBlank()) {
            return Optional.empty();
        }
        Optional<PublishedCaseResult> found = facade.publishedResult(sessionId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        PublishedCaseResult result = found.get();
        if (!result.publishableForDraft()) {
            return Optional.empty();
        }
        if (version != null && version != result.version()) {
            return Optional.empty();
        }
        if (matterId != null && !matterId.isBlank()) {
            if (result.matterId().isBlank() || !matterId.equals(result.matterId())) {
                return Optional.empty();
            }
        }
        if (tenantId != null && !tenantId.isBlank()
                && !result.tenantId().isBlank()
                && !tenantId.equals(result.tenantId())) {
            return Optional.empty();
        }
        return found;
    }
}
