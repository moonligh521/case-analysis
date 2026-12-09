package com.moonligh.caseanalysis.common.model;

import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/** 进程内假网关，供契约测试使用。 */
public final class InMemoryAiModelGateway implements AiModelGateway {

    private final ConcurrentHashMap<String, String> replies = new ConcurrentHashMap<>();
    private final AtomicReference<ModelCallRequest> lastRequest = new AtomicReference<>();

    public void enqueue(String nodeCode, String content) {
        replies.put(nodeCode, content);
    }

    public ModelCallRequest lastRequest() {
        return lastRequest.get();
    }

    @Override
    public ModelCallResult call(ModelCallRequest request, ModelCallOptions options) {
        Objects.requireNonNull(request, "request");
        lastRequest.set(request);
        String content = replies.get(request.nodeCode());
        if (content == null) {
            throw new LegalAiException("MODEL_NOT_STUBBED", "no stub for " + request.nodeCode());
        }
        return ModelCallResult.of(content, request.model(), 1L);
    }
}
