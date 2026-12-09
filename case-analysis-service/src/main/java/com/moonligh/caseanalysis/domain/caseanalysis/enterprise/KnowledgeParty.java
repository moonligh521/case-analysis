package com.moonligh.caseanalysis.domain.caseanalysis.enterprise;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

@Data
public class KnowledgeParty {
    private String id;
    private String name;
    private String subjectType;
    private List<String> roles = new ArrayList<>();
    private KnowledgeStatus status = KnowledgeStatus.CLAIMED;
    private List<String> evidenceIds = new ArrayList<>();
}
