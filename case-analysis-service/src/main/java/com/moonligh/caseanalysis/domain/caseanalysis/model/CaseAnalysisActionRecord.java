package com.moonligh.caseanalysis.domain.caseanalysis.model;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisNextStepAction;
import com.moonligh.caseanalysis.domain.caseanalysis.res.NextStepRes;
import java.time.Instant;

public record CaseAnalysisActionRecord(
        String sessionId,
        long revision,
        String actionId,
        CaseAnalysisNextStepAction action,
        String payloadFingerprint,
        String status,
        NextStepRes response,
        String errorCode,
        String errorMessage,
        Instant createdAt,
        Instant updatedAt) {

    public static CaseAnalysisActionRecord running(
            String sessionId,
            long revision,
            String actionId,
            CaseAnalysisNextStepAction action,
            NextStepRes response,
            Instant now) {
        return new CaseAnalysisActionRecord(
                sessionId, revision, actionId, action, fingerprint(revision, action),
                "RUNNING", response, null, null, now, now);
    }

    public CaseAnalysisActionRecord complete(
            String status,
            NextStepRes response,
            String errorCode,
            String errorMessage,
            Instant now) {
        return new CaseAnalysisActionRecord(
                sessionId, revision, actionId, action, payloadFingerprint,
                status, response, errorCode, errorMessage, createdAt, now);
    }

    public boolean matches(long expectedRevision, CaseAnalysisNextStepAction expectedAction) {
        return revision == expectedRevision
                && action == expectedAction
                && java.util.Objects.equals(payloadFingerprint, fingerprint(expectedRevision, expectedAction));
    }

    public static String fingerprint(long revision, CaseAnalysisNextStepAction action) {
        String payload = revision + "|" + String.valueOf(action);
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
