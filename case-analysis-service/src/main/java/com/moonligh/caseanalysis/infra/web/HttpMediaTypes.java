package com.moonligh.caseanalysis.infra.web;

import org.springframework.http.MediaType;

/**
 * HTTP 媒体类型约定。
 * <p>
 * 供 {@code @RequestMapping(produces = ...)} 等注解使用：注解属性必须是编译期常量，
 * 因此集中声明在此处，避免各 Controller 各自拼接字符串。
 */
public final class HttpMediaTypes {

    /**
     * SSE 响应 Content-Type（含 UTF-8）。
     * <p>
     * 标准值为 {@code text/event-stream}；追加 charset 便于中文事件体
     * 与部分网关/代理正确解码。
     */
    public static final String TEXT_EVENT_STREAM_UTF8 =
            MediaType.TEXT_EVENT_STREAM_VALUE + ";charset=UTF-8";

    private HttpMediaTypes() {
        // 工具类，禁止实例化
    }
}
