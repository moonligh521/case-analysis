package com.moonligh.caseanalysis.domain.caseanalysis.enterprise;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

@Data
public class KnowledgeElement {
    private String id;
    private String capabilityCode;
    private String name;
    private KnowledgeStatus status = KnowledgeStatus.MISSING;
    private String impact;
    private List<String> factIds = new ArrayList<>();
    private List<String> evidenceIds = new ArrayList<>();
}
