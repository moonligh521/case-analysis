package com.moonligh.caseanalysis.service.caseanalysis.enterprise;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph;
import java.util.List;

/** 新场景的唯一扩展点：要件、提示词 overlay、检索计划和质量规则都由能力包声明。 */
public interface ScenarioCapability {
    String code();
    boolean matches(CaseKnowledgeGraph graph);
    List<String> promptOverlays(String nodeCode);
    List<String> retrievalFocus(CaseKnowledgeGraph graph);
    void enrich(CaseKnowledgeGraph graph);
}
