package com.moonligh.caseanalysis.service.caseanalysis;

import java.time.Instant;

public record CaseAnalysisWriteActionRecord(
        String sessionId,
        String actionId,
        String actionType,
        CaseAnalysisRevisionLayer revisionLayer,
        long expectedRevision,
        String requestFingerprint,
        String status,
        String responseJson,
        String errorCode,
        String errorMessage,
        Instant createdAt,
        Instant updatedAt,
        Instant expiresAt) {

    CaseAnalysisWriteActionRecord withStatus(
            String nextStatus, String response, String code, String message, Instant now) {
        return new CaseAnalysisWriteActionRecord(
                sessionId, actionId, actionType, revisionLayer, expectedRevision,
                requestFingerprint, nextStatus, response, code, message,
                createdAt, now, expiresAt);
    }
}
