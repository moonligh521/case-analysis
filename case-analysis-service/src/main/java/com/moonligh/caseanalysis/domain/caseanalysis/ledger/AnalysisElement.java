package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import lombok.Data;

/** Canonical P03 legal-element ledger row. */
@Data
public class AnalysisElement {
    private String elementId;
    private String domain;
    private String scenarioCode;
    private String elementCode;
    private String name;
    private Importance importance = Importance.MEDIUM;
    private List<String> propositionIds = new ArrayList<>();
    private List<String> supportingFactIds = new ArrayList<>();
    private List<String> adverseFactIds = new ArrayList<>();
    private List<String> contestedFactIds = new ArrayList<>();
    private List<String> evidenceIds = new ArrayList<>();
    private SupportStatus supportStatus = SupportStatus.UNKNOWN;
    private InformationState informationState = InformationState.MISSING;
    private List<String> missingFactQuestions = new ArrayList<>();
    private BurdenParty burdenParty = BurdenParty.UNSURE;
    private BurdenType burdenType = BurdenType.UNSURE;
    private ProofStrength currentProofStrength = ProofStrength.NONE;
    private String sessionId;
    private String revision;
    private Instant createdAt;
    private List<SourceRef> sourceRefs = new ArrayList<>();
}
