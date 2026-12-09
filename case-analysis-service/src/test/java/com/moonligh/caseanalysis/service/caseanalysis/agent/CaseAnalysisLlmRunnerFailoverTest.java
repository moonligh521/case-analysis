package com.moonligh.caseanalysis.service.caseanalysis.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.common.model.AiModelGateway;
import com.moonligh.caseanalysis.common.model.ModelCallOptions;
import com.moonligh.caseanalysis.common.model.ModelCallResult;
import com.moonligh.caseanalysis.common.model.ModelCallTimeoutException;
import com.moonligh.caseanalysis.common.skills.PromptResolveCommand;
import com.moonligh.caseanalysis.common.skills.PromptResolver;
import com.moonligh.caseanalysis.common.skills.PromptSnapshot;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisModelCatalog;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptCatalog;
import com.moonligh.caseanalysis.service.caseanalysis.opinion.P05ModelPolicy;
import com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadline;
import com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadlineContext;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class CaseAnalysisLlmRunnerFailoverTest {

    @AfterEach
    void clear() {
        StageDeadlineContext.clear();
    }

    @Test
    void canFailoverRequiresDistinctModel() {
        P05ModelPolicy p = new P05ModelPolicy();
        p.setFailoverEnabled(true);
        p.setFailoverModel("qwen-plus");
        assertTrue(CaseAnalysisLlmRunner.canFailover(p, "qwen3-max"));
        assertFalse(CaseAnalysisLlmRunner.canFailover(p, "qwen-plus"));
        p.setFailoverModel("");
        assertFalse(CaseAnalysisLlmRunner.canFailover(p, "qwen3-max"));
    }

    @Test
    void firstTokenTimeoutTriggersSingleFailover() {
        AtomicInteger calls = new AtomicInteger();
        List<String> models = new ArrayList<>();
        AiModelGateway gateway = (request, options) -> {
            calls.incrementAndGet();
            models.add(request.model());
            if (calls.get() == 1) {
                throw new ModelCallTimeoutException(
                        request.nodeCode(), options.timeout().toMillis(), options.cancellationKey());
            }
            return ModelCallResult.of("{\"disputes\":[]}", request.model(), 10);
        };

        CaseAnalysisPromptCatalog promptCatalog = mock(CaseAnalysisPromptCatalog.class);
        when(promptCatalog.modelId(any(), any(), any())).thenReturn(null);
        CaseAnalysisModelCatalog modelCatalog = mock(CaseAnalysisModelCatalog.class);
        when(modelCatalog.currentModelLabel()).thenReturn("qwen3-max");
        when(modelCatalog.currentModelName()).thenReturn("qwen3-max");
        CaseAnalysisPromptBudgetGuard budgetGuard = mock(CaseAnalysisPromptBudgetGuard.class);
        when(budgetGuard.check(anyString(), any(), any(), anyString(), anyInt(), anyBoolean()))
                .thenReturn(new CaseAnalysisPromptBudgetGuard.Decision(true, Map.of("ok", true)));
        PromptResolver resolver = mock(PromptResolver.class);
        when(resolver.resolve(any(PromptResolveCommand.class))).thenReturn(new PromptSnapshot(
                "WF_CONTRACT",
                "P05_BATCH_CONTRACT_DISPUTES",
                "V1",
                "hash",
                "sys",
                "",
                null,
                Instant.now()));

        CaseAnalysisLlmRunner runner = new CaseAnalysisLlmRunner(
                promptCatalog, modelCatalog, budgetGuard, gateway, resolver);
        P05ModelPolicy policy = new P05ModelPolicy();
        policy.setFailoverEnabled(true);
        policy.setFailoverModel("qwen-plus");
        policy.setFirstTokenTimeoutMs(50);
        try {
            var f = CaseAnalysisLlmRunner.class.getDeclaredField("p05ModelPolicy");
            f.setAccessible(true);
            f.set(runner, policy);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }

        StageDeadlineContext.bind(StageDeadline.start("t", 60_000, 10_000, 10_000, 45_000));
        String out = runner.call(
                "P05_BATCH_CONTRACT_DISPUTES", null, null, "{\"disputes\":[]}",
                ModelCallOptions.of(Duration.ofSeconds(60), "sess:P05"));
        assertEquals("{\"disputes\":[]}", out);
        assertEquals(2, calls.get());
        assertEquals(List.of("qwen3-max", "qwen-plus"), models);
    }
}
