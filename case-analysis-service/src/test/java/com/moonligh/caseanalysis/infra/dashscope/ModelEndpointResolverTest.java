package com.moonligh.caseanalysis.infra.dashscope;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.dashscope.ModelEndpointResolver.Endpoint;
import com.moonligh.caseanalysis.infra.dashscope.ModelEndpointResolver.Inputs;
import org.junit.jupiter.api.Test;

class ModelEndpointResolverTest {

    @Test
    void modelKeyOverridesProvider() {
        Endpoint ep = ModelEndpointResolver.resolve(dashscope().modelApiKey("sk-model").build());
        assertEquals("sk-model", ep.apiKey());
        assertTrue(ep.dashscope());
    }

    @Test
    void openaiCompatibleDoesNotGoThroughBailian() {
        Endpoint ep = ModelEndpointResolver.resolve(dashscope()
                .protocol("openai_compatible")
                .providerApiEndpoint("https://api.deepseek.com/v1")
                .providerCompatibleBaseUrl("https://llm.example.com/compatible-mode")
                .providerWorkspaceId("ws-1")
                .build());
        assertFalse(ep.dashscope());
        assertEquals("https://api.deepseek.com", ep.chatBaseUrl());
        assertEquals("", ep.workspaceId());
    }

    @Test
    void blankProtocolDefaultsToDashscope() {
        assertTrue(ModelEndpointResolver.resolve(dashscope().protocol("").build()).dashscope());
    }

    private static InputsBuilder dashscope() {
        return new InputsBuilder()
                .protocol("dashscope")
                .providerApiKey("sk-provider")
                .providerApiEndpoint("llm.example.com")
                .providerCompatibleBaseUrl("https://llm.example.com/compatible-mode")
                .providerWorkspaceId("ws-1");
    }

    private static final class InputsBuilder {
        private String protocol = "dashscope";
        private String providerApiKey = "";
        private String providerApiEndpoint = "";
        private String providerCompatibleBaseUrl = "";
        private String providerWorkspaceId = "";
        private String modelApiKey = "";
        private String modelApiEndpoint = "";
        private String ymlApiKey = "";
        private String ymlBaseUrl = "";
        private String ymlCompatibleBaseUrl = "";
        private String ymlWorkspaceId = "";

        InputsBuilder protocol(String v) {
            protocol = v;
            return this;
        }

        InputsBuilder providerApiKey(String v) {
            providerApiKey = v;
            return this;
        }

        InputsBuilder providerApiEndpoint(String v) {
            providerApiEndpoint = v;
            return this;
        }

        InputsBuilder providerCompatibleBaseUrl(String v) {
            providerCompatibleBaseUrl = v;
            return this;
        }

        InputsBuilder providerWorkspaceId(String v) {
            providerWorkspaceId = v;
            return this;
        }

        InputsBuilder modelApiKey(String v) {
            modelApiKey = v;
            return this;
        }

        Inputs build() {
            return new Inputs(
                    protocol,
                    providerApiKey,
                    providerApiEndpoint,
                    providerCompatibleBaseUrl,
                    providerWorkspaceId,
                    modelApiKey,
                    modelApiEndpoint,
                    ymlApiKey,
                    ymlBaseUrl,
                    ymlCompatibleBaseUrl,
                    ymlWorkspaceId);
        }
    }
}
