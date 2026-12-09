package com.moonligh.caseanalysis.infra.llm;

/** 当前 LLM HTTP 调用的取消键与逐请求超时（ThreadLocal，供 RequestFactory 注册 Jetty Request）。 */
public final class LlmHttpCancellationContext {

    public record CallContext(String cancellationKey, long timeoutMs) {}

    private static final ThreadLocal<CallContext> CURRENT = new ThreadLocal<>();

    private LlmHttpCancellationContext() {}

    public static void bind(String cancellationKey, long timeoutMs) {
        if (cancellationKey == null || cancellationKey.isBlank()) {
            CURRENT.set(new CallContext(null, timeoutMs));
        } else {
            CURRENT.set(new CallContext(cancellationKey, timeoutMs));
        }
    }

    public static CallContext current() {
        return CURRENT.get();
    }

    public static void clear() {
        CURRENT.remove();
    }
}
