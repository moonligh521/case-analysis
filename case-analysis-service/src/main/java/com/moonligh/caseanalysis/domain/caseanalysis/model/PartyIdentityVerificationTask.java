package com.moonligh.caseanalysis.domain.caseanalysis.model;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.PartyVerificationStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** 主体同一性人工核验任务：不得用全链重跑替代。 */
@Data
public class PartyIdentityVerificationTask {
    private String taskId;
    /** @deprecated 使用 idempotencyKey */
    private String taskKey;
    /** SHA-256(session|revision|normalizedCandidate|normalizedKnown|role) */
    private String idempotencyKey;
    private String sessionId;
    private String factRevision;
    private String primaryPartyId;
    private String candidateName;
    private String normalizedCandidateName;
    private String knownPartyName;
    private String normalizedKnownPartyName;
    /** PLAINTIFF | DEFENDANT | PAYOR | PAYEE | UNKNOWN */
    private String role = "UNKNOWN";
    private String partyRole = "UNKNOWN";
    private List<String> sourceIds = new ArrayList<>();
    private List<String> evidenceIds = new ArrayList<>();
    private List<String> factIds = new ArrayList<>();
    private PartyVerificationStatus status = PartyVerificationStatus.PENDING_MANUAL;
    private boolean impactsCriticalFacts = true;
    private String decisionReason;
    private String resolvedBy;
    private Instant resolvedAt;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();
}
