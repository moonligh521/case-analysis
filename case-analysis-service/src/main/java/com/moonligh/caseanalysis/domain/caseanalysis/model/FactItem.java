package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** 可去重、可冲突标记的原子事实账本条目。 */
@Data
public class FactItem {
    private String factId;
    /** subject|predicate|object/value|date|contractClause */
    private String normalizedKey;
    private String subject;
    private String predicate;
    private String objectValue;
    private String value;
    private String date;
    private String contractClause;
    private String statement;
    /** USER_ASSERTED | PENDING_VERIFY | VERIFIED | REJECTED | UNRESOLVED */
    private String status;
    private Double confidence;
    private List<String> evidenceIds = new ArrayList<>();
    private List<String> conflictsWith = new ArrayList<>();
    /** ACCEPTED | REJECTED | UNRESOLVED */
    private String resolution;
    private String resolutionNote;
    private String resolvedBy;
    private LocalDateTime resolvedAt;
}
