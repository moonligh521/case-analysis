package com.moonligh.caseanalysis.service.caseanalysis.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class NodeToolPolicyResolverTest {

    private final NodeToolPolicyResolver resolver = new NodeToolPolicyResolver();

    @Test
    void retrievalAllowedOnP04AndP07() {
        assertTrue(resolver.allows("P04", NodeToolPolicyResolver.Tool.RETRIEVAL));
        assertTrue(resolver.allows("P07", NodeToolPolicyResolver.Tool.RETRIEVAL));
        assertTrue(resolver.allows("QUERY_PLAN", NodeToolPolicyResolver.Tool.RETRIEVAL));
        assertFalse(resolver.allows(null, NodeToolPolicyResolver.Tool.RETRIEVAL));
        assertTrue(NodeToolPolicyResolver.testOnlyUnscoped().allows(null, NodeToolPolicyResolver.Tool.RETRIEVAL));
    }

    @Test
    void retrievalDeniedOnProjectionAndFactNodes() {
        for (String node : new String[] {"P03", "P05", "P06", "P08", "P09", "P10", "P11"}) {
            assertFalse(resolver.allows(node, NodeToolPolicyResolver.Tool.RETRIEVAL), node);
            assertFalse(resolver.allows(node, NodeToolPolicyResolver.Tool.REPAIR), node);
        }
        assertFalse(resolver.allows("P11", NodeToolPolicyResolver.Tool.REPAIR));
    }

    @Test
    void deniedRetrievalThrowsToolPolicyViolation() {
        ToolPolicyViolationException ex = assertThrows(
                ToolPolicyViolationException.class,
                () -> resolver.require("P08", NodeToolPolicyResolver.Tool.RETRIEVAL));
        assertEquals("TOOL_POLICY_VIOLATION", ex.getCode());
        assertEquals("P08", ex.getNodeCode());
    }
}
