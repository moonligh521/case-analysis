package com.moonligh.caseanalysis.infra.web;

/**
 * SSE 运行时默认值。
 * <p>
 * 与媒体类型常量分离：超时等属于运行时配置语义，不进入注解属性。
 */
public final class SseDefaults {

    /**
     * {@link org.springframework.web.servlet.mvc.method.annotation.SseEmitter} 默认超时。
     * <p>
     * 文书起草含 RAG / LLM / Word 导出，耗时可能较长，故取 10 分钟；
     * 超时后连接关闭，前端需按错误或断开处理。
     */
    public static final long TIMEOUT_MS = 10 * 60 * 1000L;

    private SseDefaults() {
        // 工具类，禁止实例化
    }
}
