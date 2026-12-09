package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import lombok.Data;

/** Canonical P03 proposition ledger row. */
@Data
public class AnalysisProposition {
    private String propositionId;
    private String text;
    private SupportStatus status = SupportStatus.UNKNOWN;
    private InformationState informationState = InformationState.MISSING;
    private List<String> supportingFactIds = new ArrayList<>();
    private List<String> adverseFactIds = new ArrayList<>();
    private List<String> evidenceIds = new ArrayList<>();
    private BurdenParty burdenParty = BurdenParty.UNSURE;
    private BurdenType burdenType = BurdenType.UNSURE;
    private ProofStrength currentProofStrength = ProofStrength.NONE;
    private String sessionId;
    private String revision;
    private Instant createdAt;
    private List<SourceRef> sourceRefs = new ArrayList<>();
}
