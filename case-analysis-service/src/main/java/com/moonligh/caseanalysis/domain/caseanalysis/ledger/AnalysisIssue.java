package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** Canonical P04 issue ledger row. */
@Data
public class AnalysisIssue {
    public enum Role { FOUNDATIONAL, CORE, SECONDARY, DEFENSIVE, PROCEDURAL, CALCULATION }
    public enum DecisionImpact { CRITICAL, HIGH, MEDIUM, LOW }
    public enum Status { ACTIVE, INACTIVE, USER_ADDED, STALE }

    private String issueId;
    private String title;
    private String domain;
    private String scenarioCode;
    private List<String> elementCodes = new ArrayList<>();
    private Role role = Role.CORE;
    private DecisionImpact decisionImpact = DecisionImpact.MEDIUM;
    private List<String> elementIds = new ArrayList<>();
    private List<String> dependsOnIssueIds = new ArrayList<>();
    private List<String> factIds = new ArrayList<>();
    private Status status = Status.ACTIVE;
    private String sessionId;
    private String revision;
    private Instant createdAt;
    private List<SourceRef> sourceRefs = new ArrayList<>();
}
