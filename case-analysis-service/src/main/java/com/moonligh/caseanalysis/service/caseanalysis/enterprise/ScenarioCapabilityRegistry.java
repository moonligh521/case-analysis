package com.moonligh.caseanalysis.service.caseanalysis.enterprise;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 纯确定性场景选择器；支持多个 capability 同时命中。 */
@Component
@RequiredArgsConstructor
public class ScenarioCapabilityRegistry {
    private final List<ScenarioCapability> capabilities;

    public List<ScenarioCapability> resolve(CaseKnowledgeGraph graph) {
        return capabilities.stream().filter(c -> c.matches(graph)).toList();
    }

    public void enrich(CaseKnowledgeGraph graph) {
        List<ScenarioCapability> hit = resolve(graph);
        graph.setCapabilityCodes(hit.stream().map(ScenarioCapability::code).toList());
        graph.setHumanConfirmationRequired(hit.size() != 1);
        for (ScenarioCapability c : hit) c.enrich(graph);
    }

    /** 节点显式选择能力 Prompt，不允许 Agent 从自然语言自行猜测场景。 */
    public List<String> overlays(CaseKnowledgeGraph graph, String nodeCode) {
        if (graph == null) return List.of();
        return resolve(graph).stream()
                .flatMap(c -> c.promptOverlays(nodeCode).stream())
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }
}
