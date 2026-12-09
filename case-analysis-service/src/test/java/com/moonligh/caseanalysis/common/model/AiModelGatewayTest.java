package com.moonligh.caseanalysis.common.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class AiModelGatewayTest {

    @Test
    void callReturnsStubbedContentAndKeepsPolicy() {
        InMemoryAiModelGateway gateway = new InMemoryAiModelGateway();
        gateway.enqueue("P08", "{\"ok\":true}");
        ModelCallRequest request = ModelCallRequest.text(
                "P08", 9L, "qwen-plus", "sys", "user", "sess-1", List.of());

        ModelCallResult result = gateway.call(request);

        assertEquals("{\"ok\":true}", result.content());
        assertEquals("qwen-plus", result.model());
        assertSame(request, gateway.lastRequest());
        assertEquals(0.0, gateway.lastRequest().policy().temperature());
        assertEquals(Duration.ofSeconds(300), gateway.lastRequest().policy().timeout());
        assertFalse(gateway.lastRequest().policy().jsonOutput());
        assertEquals("sess-1", gateway.lastRequest().sessionId());
    }

    @Test
    void p04PolicyCapsMaxTokens() {
        ModelPolicy policy = ModelPolicy.caseAnalysis("P04");
        assertEquals(2000, policy.maxTokens());
        assertEquals(0.0, policy.temperature());
        assertEquals(8, policy.maxConnectionsPerDestination());
    }
}
