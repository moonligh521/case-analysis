package com.moonligh.caseanalysis.infra.llm;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeoutException;
import lombok.extern.log4j.Log4j2;
import org.eclipse.jetty.client.Request;
import org.springframework.util.StringUtils;

/** 登记进行中的 Jetty Request，超时时 abort 以释放连接与供应商侧资源。 */
@Log4j2
public final class LlmHttpCancellationRegistry {

    private static final ConcurrentHashMap<String, Request> ACTIVE = new ConcurrentHashMap<>();

    private LlmHttpCancellationRegistry() {}

    public static void register(String cancellationKey, Request request) {
        if (!StringUtils.hasText(cancellationKey) || request == null) {
            return;
        }
        ACTIVE.put(cancellationKey, request);
    }

    public static void unregister(String cancellationKey) {
        if (StringUtils.hasText(cancellationKey)) {
            ACTIVE.remove(cancellationKey);
        }
    }

    /** 测试/诊断：是否已登记尚未 abort 的请求。 */
    public static boolean isRegistered(String cancellationKey) {
        return StringUtils.hasText(cancellationKey) && ACTIVE.containsKey(cancellationKey);
    }

    /** 测试/诊断：读取已登记 Request（不移除）。 */
    public static Request peekRegistered(String cancellationKey) {
        return StringUtils.hasText(cancellationKey) ? ACTIVE.get(cancellationKey) : null;
    }

    /** 超时或主动取消：abort 底层 HTTP，并移除登记。 */
    public static void abort(String cancellationKey) {
        if (!StringUtils.hasText(cancellationKey)) {
            return;
        }
        Request request = ACTIVE.remove(cancellationKey);
        if (request != null) {
            try {
                request.abort(new TimeoutException("LLM call cancelled: " + cancellationKey));
                log.info("LLM HTTP aborted cancellationKey={}", cancellationKey);
            } catch (Exception e) {
                log.warn("LLM HTTP abort failed cancellationKey={}: {}", cancellationKey, e.getMessage());
            }
        }
    }
}
