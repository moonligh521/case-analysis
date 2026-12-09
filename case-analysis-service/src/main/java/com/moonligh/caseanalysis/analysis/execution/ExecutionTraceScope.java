package com.moonligh.caseanalysis.analysis.execution;

import com.moonligh.caseanalysis.analysis.CaseNodeRun;
import com.moonligh.caseanalysis.analysis.NodeRunCommand;
import com.moonligh.caseanalysis.analysis.RunOutcome;
import com.moonligh.caseanalysis.common.core.context.TenantContext;
import com.moonligh.caseanalysis.infra.caseanalysis.execution.JdbcExecutionFactRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import lombok.extern.log4j.Log4j2;

/**
 * 运行上下文：创建/结束 Trace、Run、Span。不决定业务状态、不调度下一节点、不发布成果。
 */
@Log4j2
@Component
public class ExecutionTraceScope {

    private static final ThreadLocal<Handle> HOLDER = new ThreadLocal<>();

    private final ExecutionObservabilityProperties properties;
    private final JdbcExecutionFactRepository repository;
    private final Clock clock;
    private CaseAnalysisExecutionPlatformAdapter platformAdapter;
    private com.moonligh.consult.framework.runtime.execution.ExecutionContextPropagator contextPropagator;

    @Autowired
    public ExecutionTraceScope(
            ExecutionObservabilityProperties properties,
            JdbcExecutionFactRepository repository) {
        this(properties, repository, Clock.systemUTC());
    }

    public ExecutionTraceScope(
            ExecutionObservabilityProperties properties,
            JdbcExecutionFactRepository repository,
            Clock clock) {
        this.properties = properties == null ? new ExecutionObservabilityProperties() : properties;
        this.repository = repository;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    @Autowired(required = false)
    public void setPlatformAdapter(CaseAnalysisExecutionPlatformAdapter platformAdapter) {
        this.platformAdapter = platformAdapter;
    }

    @Autowired(required = false)
    public void setContextPropagator(
            com.moonligh.consult.framework.runtime.execution.ExecutionContextPropagator contextPropagator) {
        this.contextPropagator = contextPropagator;
    }

    public Handle current() {
        Handle handle = HOLDER.get();
        return handle == null ? Handle.empty() : handle;
    }

    public Handle openTrace(String sessionId, String actionId, String action) {
        String tenantId = resolveTenant();
        String ownerId = resolveOwner();
        String traceId = UUID.randomUUID().toString().replace("-", "");
        Handle handle = new Handle(
                traceId, null, null, tenantId, ownerId, sessionId, actionId, action, new AtomicInteger(), null);
        HOLDER.set(handle);
        TenantContext.Snapshot previous = TenantContext.current();
        TenantContext.open(new TenantContext.Snapshot(
                tenantId, ownerId, traceId, previous.bizType(), sessionId));
        if (writeEnabled()) {
            repository.touchTrace(handle);
        }
        return handle;
    }

    public Handle openRun(String runId, String nodeCode, String targetType, String targetRef, String inputRevision) {
        Handle parent = current();
        String id = StringUtils.hasText(runId) ? runId : UUID.randomUUID().toString().replace("-", "");
        Handle next = parent.withRun(id, nodeCode);
        next = freezeBundle(next);
        HOLDER.set(next);
        if (writeEnabled() && StringUtils.hasText(parent.traceId())) {
            repository.ensureRun(new NodeRunCommand(
                    parent.sessionId(),
                    nodeCode,
                    targetType,
                    targetRef,
                    inputRevision,
                    parent.runId(),
                    parent.traceId(),
                    parent.actionId(),
                    parent.tenantId(),
                    parent.ownerId()));
        }
        attachPlatform(next);
        return next;
    }

    public Handle attachExistingRun(String runId, String nodeCode) {
        Handle parent = current();
        Handle next = parent.withRun(runId, nodeCode);
        next = freezeBundle(next);
        HOLDER.set(next);
        attachPlatform(next);
        return next;
    }

    public <T> T inSpan(String stageCode, Supplier<T> body) {
        ExecutionSpanCatalog.requireKnown(stageCode);
        Handle parent = current();
        String spanId = UUID.randomUUID().toString().replace("-", "");
        Instant started = clock.instant();
        int sequence = parent.sequence().incrementAndGet();
        Handle child = parent.withSpan(spanId);
        HOLDER.set(child);
        String errorCode = null;
        String status = CaseNodeRun.SUCCEEDED;
        try {
            return body.get();
        } catch (RuntimeException e) {
            status = CaseNodeRun.FAILED;
            errorCode = e.getClass().getSimpleName();
            throw e;
        } finally {
            if (writeEnabled() && StringUtils.hasText(parent.runId())) {
                try {
                    repository.insertSpan(
                            spanId,
                            parent.runId(),
                            parent.spanId(),
                            parent.tenantId(),
                            parent.sessionId(),
                            stageCode,
                            sequence,
                            status,
                            started,
                            clock.instant(),
                            null,
                            null,
                            1,
                            false,
                            Map.of(),
                            null,
                            null,
                            errorCode);
                } catch (RuntimeException observationFailure) {
                    // 运行观测是旁路：任何落库异常都不能覆盖领域主链的成功或失败结果。
                    log.warn("执行 Span 旁路记录失败 runId={} stageCode={}: {}",
                            parent.runId(), stageCode, observationFailure.getMessage());
                }
            }
            recordPlatformSpan(parent, stageCode, sequence, CaseNodeRun.FAILED.equals(status), errorCode);
            HOLDER.set(parent);
        }
    }

    public void inSpan(String stageCode, Runnable body) {
        inSpan(stageCode, () -> {
            body.run();
            return null;
        });
    }

    public void completeRun(RunOutcome outcome) {
        Handle handle = current();
        if (writeEnabled() && StringUtils.hasText(handle.runId())) {
            repository.complete(handle.runId(), outcome == null ? RunOutcome.succeeded(null, Map.of()) : outcome);
        }
        completePlatform(handle, outcome);
    }

    public void recordManifest(PromptExecutionManifest manifest) {
        Handle handle = current();
        if (!writeEnabled() || manifest == null || !StringUtils.hasText(handle.runId())) {
            return;
        }
        repository.saveManifest(handle, manifest);
        repository.updateRunHashes(handle.runId(), manifest.manifestHash(), manifest.modelPolicyHash());
        try {
            if (platformAdapter != null) {
                platformAdapter.recordManifest(handle, manifest);
            }
        } catch (RuntimeException observationFailure) {
            log.warn("platform manifest dual-write failed runId={}: {}", handle.runId(), observationFailure.getMessage());
        }
    }

    public Runnable wrap(Runnable task) {
        Handle captured = current();
        TenantContext.Snapshot tenant = TenantContext.current();
        Runnable restoreHandle = () -> {
            Handle previous = HOLDER.get();
            HOLDER.set(captured);
            try {
                TenantContext.runWith(tenant, () -> stampUsageAndRun(captured, task));
            } finally {
                if (previous == null) {
                    HOLDER.remove();
                } else {
                    HOLDER.set(previous);
                }
            }
        };
        if (contextPropagator != null && StringUtils.hasText(captured.runId()) && StringUtils.hasText(captured.traceId())) {
            return contextPropagator.wrap(CaseAnalysisExecutionBridge.context(captured, null, captured.releaseBundleId()), restoreHandle);
        }
        return restoreHandle;
    }

    public <T> Callable<T> wrap(Callable<T> task) {
        Handle captured = current();
        TenantContext.Snapshot tenant = TenantContext.current();
        return () -> {
            Handle previous = HOLDER.get();
            HOLDER.set(captured);
            TenantContext.Snapshot previousTenant = TenantContext.current();
            TenantContext.open(tenant);
            try {
                return stampUsageAndCall(captured, task);
            } finally {
                TenantContext.open(previousTenant);
                if (previous == null) {
                    HOLDER.remove();
                } else {
                    HOLDER.set(previous);
                }
            }
        };
    }

    private static void stampUsageAndRun(Handle captured, Runnable task) {
        com.moonligh.caseanalysis.infra.llmusage.LlmUsageAttribution attr = usageAttribution(captured);
        com.moonligh.caseanalysis.infra.llmusage.LlmUsageScope.runWith(attr, task);
    }

    private static <T> T stampUsageAndCall(Handle captured, Callable<T> task) throws Exception {
        com.moonligh.caseanalysis.infra.llmusage.LlmUsageAttribution attr = usageAttribution(captured);
        try {
            return com.moonligh.caseanalysis.infra.llmusage.LlmUsageScope.runWith(attr, () -> {
                try {
                    return task.call();
                } catch (RuntimeException | Error e) {
                    throw e;
                } catch (Exception e) {
                    throw new java.util.concurrent.CompletionException(e);
                }
            });
        } catch (java.util.concurrent.CompletionException wrapped) {
            Throwable cause = wrapped.getCause();
            if (cause instanceof Exception ex) {
                throw ex;
            }
            throw wrapped;
        }
    }

    private static com.moonligh.caseanalysis.infra.llmusage.LlmUsageAttribution usageAttribution(Handle captured) {
        String attachment = com.moonligh.caseanalysis.infra.llmusage.LlmUsageScope.current().attachmentId();
        return com.moonligh.caseanalysis.infra.llmusage.LlmUsageAttribution.fromExecution(
                captured.tenantId(),
                com.moonligh.consult.framework.runtime.contract.AggregateTypes.CASE_ANALYSIS,
                captured.sessionId(),
                captured.runId(),
                CaseAnalysisExecutionBridge.stageFor(captured.action(), captured.nodeCode()),
                captured.releaseBundleId(),
                attachment);
    }

    public void close() {
        HOLDER.remove();
    }

    public boolean writeEnabled() {
        return properties.isWriteEnabled() && repository != null && repository.available();
    }

    private void attachPlatform(Handle handle) {
        try {
            if (platformAdapter != null) {
                platformAdapter.attachRun(handle);
            }
        } catch (RuntimeException observationFailure) {
            log.warn("platform run dual-write failed runId={}: {}", handle.runId(), observationFailure.getMessage());
        }
    }

    private void recordPlatformSpan(Handle handle, String stageCode, int sequence, boolean failed, String errorCode) {
        try {
            if (platformAdapter != null) {
                platformAdapter.recordSpan(handle, stageCode, sequence, failed, errorCode);
            }
        } catch (RuntimeException observationFailure) {
            log.warn("platform span dual-write failed runId={} stageCode={}: {}",
                    handle.runId(), stageCode, observationFailure.getMessage());
        }
    }

    private void completePlatform(Handle handle, RunOutcome outcome) {
        try {
            if (platformAdapter != null) {
                platformAdapter.complete(handle, outcome);
            }
        } catch (RuntimeException observationFailure) {
            log.warn("platform complete dual-write failed runId={}: {}", handle.runId(), observationFailure.getMessage());
        }
    }

    private String resolveTenant() {
        String tenant = TenantContext.current().tenantId();
        if (StringUtils.hasText(tenant)) {
            return tenant;
        }
        return properties.getDefaultTenantId();
    }

    private String resolveOwner() {
        return TenantContext.current().userId();
    }

    private Handle freezeBundle(Handle handle) {
        if (platformAdapter == null || handle == null || !StringUtils.hasText(handle.runId())) {
            return handle;
        }
        try {
            String bundleId = platformAdapter.freezeBundleId(handle);
            return handle.withBundle(bundleId);
        } catch (com.moonligh.consult.framework.runtime.governance.ReleaseBundleRequiredException hardGate) {
            throw hardGate;
        } catch (RuntimeException observationFailure) {
            log.warn("freeze release bundle failed runId={}: {}", handle.runId(), observationFailure.getMessage());
            return handle;
        }
    }

    public record Handle(
            String traceId,
            String runId,
            String spanId,
            String tenantId,
            String ownerId,
            String sessionId,
            String actionId,
            String action,
            AtomicInteger sequence,
            String nodeCode,
            String releaseBundleId) {

        public Handle(
                String traceId,
                String runId,
                String spanId,
                String tenantId,
                String ownerId,
                String sessionId,
                String actionId,
                String action,
                AtomicInteger sequence,
                String nodeCode) {
            this(traceId, runId, spanId, tenantId, ownerId, sessionId, actionId, action, sequence, nodeCode, null);
        }

        public static Handle empty() {
            return new Handle(null, null, null, null, null, null, null, null, new AtomicInteger(), null, null);
        }

        Handle withRun(String nextRunId, String nextNodeCode) {
            return new Handle(
                    traceId, nextRunId, spanId, tenantId, ownerId, sessionId, actionId, action, sequence,
                    nextNodeCode, releaseBundleId);
        }

        Handle withSpan(String nextSpanId) {
            return new Handle(
                    traceId, runId, nextSpanId, tenantId, ownerId, sessionId, actionId, action, sequence,
                    nodeCode, releaseBundleId);
        }

        Handle withBundle(String nextBundleId) {
            return new Handle(
                    traceId, runId, spanId, tenantId, ownerId, sessionId, actionId, action, sequence,
                    nodeCode, nextBundleId);
        }
    }
}
