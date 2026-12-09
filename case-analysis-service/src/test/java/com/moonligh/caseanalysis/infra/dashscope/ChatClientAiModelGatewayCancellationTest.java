package com.moonligh.caseanalysis.infra.dashscope;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.common.model.ModelCallOptions;
import com.moonligh.caseanalysis.common.model.ModelCallRequest;
import com.moonligh.caseanalysis.common.model.ModelCallTimeoutException;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisModelCatalog;
import com.moonligh.caseanalysis.infra.llm.LlmHttpCancellationContext;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;

@ExtendWith(MockitoExtension.class)
class ChatClientAiModelGatewayCancellationTest {

    @Mock
    private CaseAnalysisModelCatalog modelCatalog;

    @Mock
    private ChatClient.ChatClientRequestSpec requestSpec;

    @Mock
    private ChatClient.CallResponseSpec responseSpec;

    @Test
    void bindsCancellationContextOnWorkerThreadBeforeInvokeChat() throws Exception {
        CountDownLatch enteredCall = new CountDownLatch(1);
        CountDownLatch releaseCall = new CountDownLatch(1);
        AtomicReference<LlmHttpCancellationContext.CallContext> ctxOnWorker = new AtomicReference<>();

        when(modelCatalog.prompt(any(), anyString(), any())).thenReturn(requestSpec);
        when(requestSpec.system(anyString())).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.call()).thenAnswer(invocation -> {
            ctxOnWorker.set(LlmHttpCancellationContext.current());
            enteredCall.countDown();
            assertTrue(releaseCall.await(5, TimeUnit.SECONDS));
            return responseSpec;
        });
        when(responseSpec.content()).thenReturn("{\"ok\":true}");

        ChatClientAiModelGateway gateway = new ChatClientAiModelGateway(modelCatalog);
        ModelCallRequest request = ModelCallRequest.text(
                "P03", 1L, "qwen-test", "sys", "user", "sess", List.of());

        Thread caller = new Thread(() -> gateway.call(
                request, ModelCallOptions.of(Duration.ofSeconds(5), "worker-bind-key")));
        caller.start();

        assertTrue(enteredCall.await(3, TimeUnit.SECONDS));
        assertNotNull(ctxOnWorker.get());
        assertEquals("worker-bind-key", ctxOnWorker.get().cancellationKey());
        assertTrue(ctxOnWorker.get().timeoutMs() >= 5000);

        releaseCall.countDown();
        caller.join(5000);
        assertFalse(caller.isAlive());
    }

    @Test
    void throwsTimeoutWhenInvokeChatExceedsBudget() throws Exception {
        CountDownLatch enteredCall = new CountDownLatch(1);
        when(modelCatalog.prompt(any(), anyString(), any())).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.call()).thenAnswer(invocation -> {
            enteredCall.countDown();
            Thread.sleep(500);
            return responseSpec;
        });

        ChatClientAiModelGateway gateway = new ChatClientAiModelGateway(modelCatalog);
        ModelCallRequest request = ModelCallRequest.text(
                "P03", 1L, "qwen-test", null, "user", "sess", List.of());

        AtomicReference<ModelCallTimeoutException> timeout = new AtomicReference<>();
        Thread caller = new Thread(() -> {
            try {
                gateway.call(request, ModelCallOptions.of(Duration.ofMillis(80), "timeout-key"));
            } catch (ModelCallTimeoutException e) {
                timeout.set(e);
            }
        });
        caller.start();

        assertTrue(enteredCall.await(2, TimeUnit.SECONDS));
        caller.join(3000);
        assertNotNull(timeout.get());
        assertEquals("P03", timeout.get().nodeCode());
        assertEquals("timeout-key", timeout.get().cancellationKey());
    }
}
