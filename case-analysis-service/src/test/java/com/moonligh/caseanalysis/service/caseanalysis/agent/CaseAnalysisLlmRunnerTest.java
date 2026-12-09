package com.moonligh.caseanalysis.service.caseanalysis.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.common.model.AiModelGateway;
import com.moonligh.caseanalysis.common.model.ModelCallOptions;
import com.moonligh.caseanalysis.common.model.ModelCallRequest;
import com.moonligh.caseanalysis.common.model.ModelCallResult;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisModelCatalog;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptCatalog;
import com.moonligh.caseanalysis.infra.llmusage.LlmUsageAttribution;
import com.moonligh.caseanalysis.infra.llmusage.LlmUsageScope;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CaseAnalysisLlmRunnerTest {

    @Mock
    private CaseAnalysisPromptCatalog promptCatalog;
    @Mock
    private CaseAnalysisModelCatalog modelCatalog;
    @Mock
    private AiModelGateway aiModelGateway;

    @Test
    void callForwardsModelTimeoutTemperatureAndSessionWithoutJsonSchema() {
        when(promptCatalog.systemPrompt(eq("P08"), eq("CONTRACT"), eq("买卖"), any()))
                .thenReturn("system-prompt");
        when(promptCatalog.modelId("P08", "CONTRACT", "买卖")).thenReturn(9L);
        when(modelCatalog.currentModelLabel()).thenReturn("qwen-plus #9");
        when(modelCatalog.currentModelName()).thenReturn("qwen-plus");
        when(aiModelGateway.call(any(ModelCallRequest.class), any(ModelCallOptions.class)))
                .thenReturn(ModelCallResult.of("{\"ok\":true}", "qwen-plus", 12));

        CaseAnalysisLlmRunner runner = new CaseAnalysisLlmRunner(
                promptCatalog, modelCatalog, new CaseAnalysisPromptBudgetGuard(), aiModelGateway,
                new com.moonligh.caseanalysis.infra.caprompt.CatalogPromptResolver(promptCatalog));

        String out = LlmUsageScope.runWith(
                LlmUsageAttribution.session("sess-1"),
                () -> runner.call("P08", "CONTRACT", "买卖", "{\"facts\":[]}"));

        assertEquals("{\"ok\":true}", out);
        ArgumentCaptor<ModelCallRequest> requestCaptor = ArgumentCaptor.forClass(ModelCallRequest.class);
        ArgumentCaptor<ModelCallOptions> optionsCaptor = ArgumentCaptor.forClass(ModelCallOptions.class);
        verify(aiModelGateway).call(requestCaptor.capture(), optionsCaptor.capture());
        ModelCallRequest request = requestCaptor.getValue();
        ModelCallOptions options = optionsCaptor.getValue();
        assertEquals("qwen-plus", request.model());
        assertEquals(0.0, request.policy().temperature());
        assertEquals(Duration.ofSeconds(300), request.policy().timeout());
        assertEquals(Duration.ofSeconds(300), options.timeout());
        assertEquals("sess-1:P08", options.cancellationKey());
        assertFalse(request.policy().jsonOutput());
        assertEquals("sess-1", request.sessionId());
        assertEquals("P08", request.nodeCode());
        assertEquals("system-prompt", request.systemPrompt());
    }
}
