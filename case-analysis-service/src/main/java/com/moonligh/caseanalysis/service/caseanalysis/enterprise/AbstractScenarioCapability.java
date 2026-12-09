package com.moonligh.caseanalysis.service.caseanalysis.enterprise;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.KnowledgeElement;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.KnowledgeStatus;
import com.moonligh.caseanalysis.service.caseanalysis.quality.GraphPendingCheckSupport;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PendingCheckFactory;
import java.util.List;

abstract class AbstractScenarioCapability implements ScenarioCapability {
    protected static String source(CaseKnowledgeGraph graph) {
        return ((graph.getUserSummary() == null ? "" : graph.getUserSummary()) + " "
                + graph.getEvents().stream().map(e -> e.getDescription() == null ? "" : e.getDescription())
                .reduce("", (a, b) -> a + " " + b)).toLowerCase();
    }
    protected static void addElement(
            CaseKnowledgeGraph graph, String capabilityCode, String name, String impact, String... words) {
        addElement(graph, capabilityCode, name, impact, true, words);
    }

    protected static void addElement(
            CaseKnowledgeGraph graph,
            String capabilityCode,
            String name,
            String impact,
            boolean createsPendingCheck,
            String... words) {
        String source = source(graph);
        boolean hit = java.util.Arrays.stream(words).anyMatch(source::contains);
        KnowledgeElement e = new KnowledgeElement();
        e.setId(codeId(graph, name));
        e.setCapabilityCode(capabilityCode);
        e.setName(name);
        e.setStatus(hit ? KnowledgeStatus.CLAIMED : KnowledgeStatus.MISSING);
        e.setImpact(impact);
        graph.getLegalElements().add(e);
        if (!hit && createsPendingCheck) {
            GraphPendingCheckSupport.add(
                    graph, PendingCheckFactory.scenarioElementMissing(capabilityCode, name, impact));
        }
    }
    private static String codeId(CaseKnowledgeGraph graph, String name) {
        return (graph.getCaseId() == null ? "case" : graph.getCaseId()) + ":" + name;
    }
    protected static List<String> overlay(String capability, String nodeCode) {
        return List.of("OVL_" + capability + "_" + nodeCode);
    }
}
