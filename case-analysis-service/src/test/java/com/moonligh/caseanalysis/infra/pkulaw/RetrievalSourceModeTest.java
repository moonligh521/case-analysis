package com.moonligh.caseanalysis.infra.pkulaw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RetrievalSourceModeTest {

    @Test
    void aliasesMapToCanonicalModes() {
        assertEquals(RetrievalSourceMode.SELF, RetrievalSourceMode.normalize("self"));
        assertEquals(RetrievalSourceMode.SELF, RetrievalSourceMode.normalize("MILVUS"));
        assertEquals(RetrievalSourceMode.SELF, RetrievalSourceMode.normalize("自建"));
        assertEquals(RetrievalSourceMode.MCP, RetrievalSourceMode.normalize("mcp"));
        assertEquals(RetrievalSourceMode.MCP, RetrievalSourceMode.normalize("pkulaw"));
        assertEquals(RetrievalSourceMode.HYBRID, RetrievalSourceMode.normalize("hybrid"));
        assertEquals(RetrievalSourceMode.HYBRID, RetrievalSourceMode.normalize("auto"));
    }

    @Test
    void blankDefaultsToMcp() {
        assertEquals(RetrievalSourceMode.MCP, RetrievalSourceMode.normalize(null));
        assertEquals(RetrievalSourceMode.MCP, RetrievalSourceMode.normalize("  "));
    }

    @Test
    void helpers() {
        assertTrue(RetrievalSourceMode.isSelf("self"));
        assertTrue(RetrievalSourceMode.isMcp("mcp"));
        assertTrue(RetrievalSourceMode.isHybrid("hybrid"));
    }
}
