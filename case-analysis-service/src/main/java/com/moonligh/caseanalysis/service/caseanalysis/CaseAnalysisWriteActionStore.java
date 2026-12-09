package com.moonligh.caseanalysis.service.caseanalysis;

import java.time.Instant;
import java.util.Optional;

public interface CaseAnalysisWriteActionStore {
    Optional<CaseAnalysisWriteActionRecord> find(String sessionId, String actionId);

    boolean claim(CaseAnalysisWriteActionRecord record);

    boolean transition(
            String sessionId,
            String actionId,
            String expectedStatus,
            String nextStatus,
            String responseJson,
            String errorCode,
            String errorMessage,
            Instant updatedAt);
}
