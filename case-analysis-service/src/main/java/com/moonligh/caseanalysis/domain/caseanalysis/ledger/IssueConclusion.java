package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.Data;
import com.fasterxml.jackson.annotation.JsonInclude;

/** Single authoritative P05 entity-reasoning snapshot for an issue. */
@Data
public class IssueConclusion {
    public enum ConclusionType { SUPPORTIVE, ADVERSE, CONDITIONAL, UNDETERMINED }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String conclusionId;
    private String issueId;
    private List<String> supportingElementIds = new ArrayList<>();
    private List<String> adverseElementIds = new ArrayList<>();
    private List<String> unknownElementIds = new ArrayList<>();
    private List<String> authorityRefs = new ArrayList<>();
    private List<String> counterAuthorityRefs = new ArrayList<>();
    private Map<String, String> partyArguments = new java.util.LinkedHashMap<>();
    private List<String> establishedFactIds = new ArrayList<>();
    private List<String> unprovenElementIds = new ArrayList<>();
    private List<String> evidenceGapIds = new ArrayList<>();
    private List<String> nextActions = new ArrayList<>();
    private ConclusionType conclusionType = ConclusionType.UNDETERMINED;
    private String conclusion;
    private List<String> conditions = new ArrayList<>();
    private String sessionId;
    private String revision;
    private Instant createdAt;
    private List<SourceRef> sourceRefs = new ArrayList<>();
}
