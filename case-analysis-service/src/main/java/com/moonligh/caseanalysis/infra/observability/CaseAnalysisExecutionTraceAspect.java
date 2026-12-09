package com.moonligh.caseanalysis.infra.observability;

import com.moonligh.caseanalysis.service.caseanalysis.logging.CaseAnalysisInvocationLog;
import java.lang.reflect.Array;
import java.util.Collection;
import java.util.Map;
import lombok.extern.log4j.Log4j2;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;

/**
 * 案情分析核心代码的函数级执行轨迹。
 *
 * <p>记录每个入口/服务/编排/OCR 方法的入参摘要、返回摘要、耗时和异常；完整材料不写普通日志，
 * 通过会话快照与旁路评测记录查看，避免泄漏当事人隐私。</p>
 */
@Aspect
@Component
@Log4j2
public class CaseAnalysisExecutionTraceAspect {

    private final ObservationRegistry observationRegistry;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.analysis.execution.ExecutionTraceScope executionTraceScope;

    public CaseAnalysisExecutionTraceAspect(ObservationRegistry observationRegistry) {
        this.observationRegistry = observationRegistry;
    }

    @Around("execution(public * com.moonligh.caseanalysis.controller.caseanalysis..*(..))"
            + " || execution(public * com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisNextStepService.*(..))"
            + " || execution(public * com.moonligh.caseanalysis.service.caseanalysis.agent.CaseAnalysisLlmRunner.*(..))"
            + " || execution(public * com.moonligh.caseanalysis.infra.pkulaw..*(..))"
            + " || execution(public * com.moonligh.caseanalysis.infra.ocr.DashScopeVisionOcrClient.*(..))"
            + " || execution(public * com.moonligh.caseanalysis.infra.docparse.PageOcrExecutor.*(..))")
    public Object trace(ProceedingJoinPoint point) throws Throwable {
        MethodSignature signature = (MethodSignature) point.getSignature();
        String method = signature.getDeclaringType().getSimpleName() + "." + signature.getName();
        String input = formatArgs(signature.getParameterNames(), point.getArgs());
        long started = System.currentTimeMillis();
        var handle = executionTraceScope == null
                ? null
                : executionTraceScope.current();
        Observation observation = Observation.start("legal.case-analysis.execution", observationRegistry)
                .lowCardinalityKeyValue("component", signature.getDeclaringType().getSimpleName())
                .lowCardinalityKeyValue("method", signature.getName())
                .lowCardinalityKeyValue("session.present", CaseAnalysisInvocationLog.sessionId() == null ? "false" : "true")
                .lowCardinalityKeyValue("traceId", handle == null || handle.traceId() == null ? "-" : handle.traceId())
                .lowCardinalityKeyValue("runId", handle == null || handle.runId() == null ? "-" : handle.runId());
        log.info("案情分析 [代码] ENTER sessionId={} traceId={} runId={} spanId={} method={} args={}",
                CaseAnalysisInvocationLog.sessionId(),
                handle == null ? "-" : handle.traceId(),
                handle == null ? null : handle.runId(),
                handle == null ? null : handle.spanId(),
                method, input);
        try {
            Object result = point.proceed();
            log.info("案情分析 [代码] EXIT sessionId={} method={} elapsedMs={} result={}",
                    CaseAnalysisInvocationLog.sessionId(), method, System.currentTimeMillis() - started, summarize(result));
            observation.stop();
            return result;
        } catch (Throwable error) {
            observation.error(error);
            observation.stop();
            log.warn("案情分析 [代码] THROW sessionId={} method={} elapsedMs={} errorType={} error={}",
                    CaseAnalysisInvocationLog.sessionId(), method, System.currentTimeMillis() - started,
                    error.getClass().getSimpleName(), CaseAnalysisInvocationLog.preview(error.getMessage()));
            throw error;
        }
    }

    private static String formatArgs(String[] names, Object[] values) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; values != null && i < values.length; i++) {
            if (i > 0) out.append(", ");
            out.append(names != null && i < names.length ? names[i] : "arg" + i).append('=').append(summarize(values[i]));
        }
        return out.toString();
    }

    private static String summarize(Object value) {
        if (value == null) return "null";
        if (value instanceof CharSequence text) return "text(chars=" + text.length() + ",preview=" + CaseAnalysisInvocationLog.preview(text.toString()) + ")";
        if (value instanceof Collection<?> items) return value.getClass().getSimpleName() + "(size=" + items.size() + ")";
        if (value instanceof Map<?, ?> map) return value.getClass().getSimpleName() + "(keys=" + map.keySet() + ")";
        if (value.getClass().isArray()) return value.getClass().getComponentType().getSimpleName() + "[](size=" + Array.getLength(value) + ")";
        return value.getClass().getSimpleName() + "(" + CaseAnalysisInvocationLog.preview(String.valueOf(value)) + ")";
    }
}
