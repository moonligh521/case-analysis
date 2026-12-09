package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisActionRecord;
import java.util.Optional;

public interface CaseAnalysisActionIdempotencyStore {

    Optional<CaseAnalysisActionRecord> find(String sessionId, String actionId);

    default Optional<CaseAnalysisActionRecord> find(String sessionId, long revision, String actionId) {
        return find(sessionId, actionId).filter(record -> record.revision() == revision);
    }

    boolean claim(CaseAnalysisActionRecord record);

    void update(CaseAnalysisActionRecord record);
}
