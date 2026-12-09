package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Data;

/** Current-revision, proposition-specific evidence projection used by P09. */
@Data
public class EvidenceMatrixRow {
    private String rowId;
    private String propositionId;
    private BurdenParty burdenParty = BurdenParty.UNSURE;
    private List<String> evidenceIds = new ArrayList<>();
    private List<String> adverseEvidenceIds = new ArrayList<>();
    private ProofStrength proofStrength = ProofStrength.NONE;
    private String risk;
    private String gap;
    private String action;
    private List<String> elementIds = new ArrayList<>();
    private String priority;
    private String sessionId;
    private String revision;
    private Instant createdAt;
    private List<SourceRef> sourceRefs = new ArrayList<>();
    /** Per-evidence display catalog retained for lossless P09 reconstruction. */
    private Map<String, String> evidenceLocators = new LinkedHashMap<>();
    private Map<String, String> evidenceDisplayNames = new LinkedHashMap<>();
}
