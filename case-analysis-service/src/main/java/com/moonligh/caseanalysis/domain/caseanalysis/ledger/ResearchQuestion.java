package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** Canonical P04 legal-research question. */
@Data
public class ResearchQuestion {
    public enum Type { PRIMARY, COUNTER, EXCEPTION, PROCEDURAL }
    public enum Priority { CRITICAL, HIGH, MEDIUM, LOW }
    public enum ExpectedAuthorityType { NORMATIVE, CASE, BOTH }
    public enum CoverageStatus { COMPLETE, PARTIAL, CRITICAL_GAP, NO_AUTHORITY }

    private String rqId;
    private String query;
    private String domain;
    private String scenarioCode;
    private List<String> issueIds = new ArrayList<>();
    private List<String> elementIds = new ArrayList<>();
    private List<String> elementCodes = new ArrayList<>();
    private Type type = Type.PRIMARY;
    private Priority priority = Priority.MEDIUM;
    private ExpectedAuthorityType expectedAuthorityType = ExpectedAuthorityType.BOTH;
    private CoverageStatus coverageStatus = CoverageStatus.PARTIAL;
    private List<String> coverageNotes = new ArrayList<>();
    private String sessionId;
    private String revision;
    private Instant createdAt;
    private List<SourceRef> sourceRefs = new ArrayList<>();
}
