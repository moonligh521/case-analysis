package com.moonligh.caseanalysis.service.caseanalysis.enterprise;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.KnowledgeEvent;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PendingCheckIds;
import java.util.List;
import org.junit.jupiter.api.Test;

class ScenarioCapabilityRegistryTest {
    @Test
    void supportsMixedCapabilitiesAndElementGaps() {
        CaseKnowledgeGraph graph = new CaseKnowledgeGraph();
        graph.setCaseId("c1");
        graph.setUserSummary("买卖合同履行期间发生产品事故，造成受伤。");
        KnowledgeEvent event = new KnowledgeEvent();
        event.setDescription("已交付产品后发生事故，受害人受伤。");
        graph.setEvents(List.of(event));
        ScenarioCapabilityRegistry registry = new ScenarioCapabilityRegistry(
                List.of(new ContractScenarioCapability(), new TortScenarioCapability()));
        registry.enrich(graph);
        assertEquals(List.of("CONTRACT", "TORT"), graph.getCapabilityCodes());
        assertTrue(graph.isHumanConfirmationRequired());
        assertTrue(graph.getLegalElements().stream().anyMatch(e -> "因果关系".equals(e.getName())));
        assertTrue(graph.getPendingCheckItems().stream()
                .anyMatch(p -> p.getCheckId() != null
                        && p.getCheckId().startsWith(PendingCheckIds.SCENARIO_PREFIX + "CONTRACT:")
                        && p.getMessage() != null
                        && p.getMessage().contains("付款条件与期限")));
        assertTrue(graph.getPendingChecks().stream().anyMatch(x -> x.contains("付款条件与期限")));
    }
}
