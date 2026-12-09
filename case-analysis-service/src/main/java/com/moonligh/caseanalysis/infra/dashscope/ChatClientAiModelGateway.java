package com.moonligh.caseanalysis.infra.dashscope;

import com.moonligh.caseanalysis.common.model.AiModelGateway;
import com.moonligh.caseanalysis.common.model.ModelCallOptions;
import com.moonligh.caseanalysis.common.model.ModelCallRequest;
import com.moonligh.caseanalysis.common.model.ModelCallResult;
import com.moonligh.caseanalysis.common.model.ModelCallTimeoutException;
import com.moonligh.caseanalysis.common.model.ModelPolicy;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisModelCatalog;
import com.moonligh.caseanalysis.infra.llm.LlmHttpCancellationContext;
import com.moonligh.caseanalysis.infra.llm.LlmHttpCancellationRegistry;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * ChatClient facade；cancellationKey 在 worker 线程 bind，超时时 abort 底层 Jetty HTTP。
 */
@Component
@RequiredArgsConstructor
public class ChatClientAiModelGateway implements AiModelGateway {

    private final CaseAnalysisModelCatalog modelCatalog;
    private final ExecutorService timeoutExecutor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "llm-timeout-call");
        t.setDaemon(true);
        return t;
    });

    @Override
    public ModelCallResult call(ModelCallRequest request, ModelCallOptions options) {
        long started = System.currentTimeMillis();
        ModelCallOptions effective = options == null ? ModelCallOptions.defaults() : options;
        Duration timeout = effective.timeout() == null ? ModelPolicy.DEFAULT_TIMEOUT : effective.timeout();
        long timeoutMs = Math.max(1, timeout.toMillis());
        String cancelKey = effective.cancellationKey();

        Future<String> future = timeoutExecutor.submit(() -> {
            LlmHttpCancellationContext.bind(cancelKey, timeoutMs);
            try {
                return invokeChat(request);
            } finally {
                LlmHttpCancellationContext.clear();
                LlmHttpCancellationRegistry.unregister(cancelKey);
            }
        });
        try {
            String content = future.get(timeoutMs, TimeUnit.MILLISECONDS);
            return ModelCallResult.of(content, request.model(), System.currentTimeMillis() - started);
        } catch (TimeoutException e) {
            future.cancel(true);
            LlmHttpCancellationRegistry.abort(cancelKey);
            throw new ModelCallTimeoutException(request.nodeCode(), timeoutMs, cancelKey);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("案情分析 LLM 调用失败：" + cause.getMessage(), cause);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            future.cancel(true);
            LlmHttpCancellationRegistry.abort(cancelKey);
            throw new ModelCallTimeoutException(request.nodeCode(), timeoutMs, cancelKey);
        }
    }

    private String invokeChat(ModelCallRequest request) {
        try {
            // request.model() 非空时覆盖目录默认名（P05 failover）
            var spec = modelCatalog.prompt(request.modelId(), request.nodeCode(), request.model());
            if (StringUtils.hasText(request.systemPrompt())) {
                spec = spec.system(request.systemPrompt());
            }
            spec = spec.user(request.userPrompt());
            if (!request.toolObjects().isEmpty()) {
                spec = spec.tools(request.toolObjects().toArray());
            }
            return spec.call().content();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("案情分析 LLM 调用失败：" + e.getMessage(), e);
        }
    }

    public void cancel(String cancellationKey) {
        LlmHttpCancellationRegistry.abort(cancellationKey);
    }
}
