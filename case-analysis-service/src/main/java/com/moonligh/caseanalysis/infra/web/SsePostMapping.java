package com.moonligh.caseanalysis.infra.web;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.core.annotation.AliasFor;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * SSE POST 组合注解：固定 {@code produces = text/event-stream;charset=UTF-8}。
 * <p>
 * 使用 {@link RequestMapping} 而非 {@code @PostMapping} 作元注解：
 * {@code @PostMapping} 的 {@code @Target} 仅含 METHOD，不能标在注解类型上。
 * <p>
 * 用法示例：{@code @SsePostMapping("/draft/stream")}
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@RequestMapping(method = RequestMethod.POST, produces = HttpMediaTypes.TEXT_EVENT_STREAM_UTF8)
public @interface SsePostMapping {

    /** 映射名称，透传给 {@link RequestMapping#name()}。 */
    @AliasFor(annotation = RequestMapping.class)
    String name() default "";

    /** 路径别名，等同 {@link #path()}。 */
    @AliasFor(annotation = RequestMapping.class)
    String[] value() default {};

    /** 请求路径。 */
    @AliasFor(annotation = RequestMapping.class)
    String[] path() default {};

    /** 请求参数条件。 */
    @AliasFor(annotation = RequestMapping.class)
    String[] params() default {};

    /** 请求头条件。 */
    @AliasFor(annotation = RequestMapping.class)
    String[] headers() default {};

    /** 消费的 Content-Type（如 application/json；SSE 出站类型已由 produces 锁定）。 */
    @AliasFor(annotation = RequestMapping.class)
    String[] consumes() default {};
}
