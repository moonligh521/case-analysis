package com.moonligh.caseanalysis.domain.caseanalysis.enterprise;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

@Data
public class KnowledgeEvent {
    private String id;
    private String eventType;
    private String occurredAt;
    private String description;
    private KnowledgeStatus status = KnowledgeStatus.CLAIMED;
    private List<String> partyIds = new ArrayList<>();
    private List<String> evidenceIds = new ArrayList<>();
}
