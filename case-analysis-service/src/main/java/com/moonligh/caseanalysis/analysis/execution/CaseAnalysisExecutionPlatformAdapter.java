package com.moonligh.caseanalysis.analysis.execution;

import com.moonligh.caseanalysis.analysis.RunOutcome;
import com.moonligh.consult.framework.runtime.contract.AggregateRef;
import com.moonligh.consult.framework.runtime.contract.AggregateTypes;
import com.moonligh.consult.framework.runtime.contract.StageCodeRegistry;
import com.moonligh.consult.framework.runtime.execution.ExecutionTracePort;
import com.moonligh.consult.framework.runtime.execution.PromptManifestReceipt;
import com.moonligh.consult.framework.runtime.execution.StartRunCommand;
import com.moonligh.consult.framework.runtime.execution.StartSpanCommand;
import com.moonligh.consult.framework.runtime.execution.SpanOutcome;
import com.moonligh.consult.framework.runtime.governance.ReleaseBundleRef;
import com.moonligh.consult.framework.runtime.governance.ReleaseBundleRequiredException;
import com.moonligh.consult.framework.runtime.governance.ReleaseGovernancePort;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import lombok.extern.log4j.Log4j2;
import org.springframework.util.StringUtils;

/**
 * 案情旁路双写平台 Receipt。失败只告警，不改变 P11 或业务返回值。
 * <p>例外：开启 requireBundleForRun 时，未能冻结 Bundle 会硬失败阻断开跑。</p>
 */
@Log4j2
public class CaseAnalysisExecutionPlatformAdapter {

    private final ExecutionTracePort port;
    private final Executor executor;
    private final boolean writeEnabled;
    private final ReleaseGovernancePort governance;
    private final boolean requireBundleForRun;
    private final ConcurrentLinkedQueue<Runnable> outbox = new ConcurrentLinkedQueue<>();

    public CaseAnalysisExecutionPlatformAdapter(ExecutionTracePort port, Executor executor, boolean writeEnabled) {
        this(port, executor, writeEnabled, null, false);
    }

    public CaseAnalysisExecutionPlatformAdapter(
            ExecutionTracePort port, Executor executor, boolean writeEnabled, ReleaseGovernancePort governance) {
        this(port, executor, writeEnabled, governance, false);
    }

    public CaseAnalysisExecutionPlatformAdapter(
            ExecutionTracePort port,
            Executor executor,
            boolean writeEnabled,
            ReleaseGovernancePort governance,
            boolean requireBundleForRun) {
        this.port = port;
        this.executor = executor == null ? Runnable::run : executor;
        this.writeEnabled = writeEnabled && port != null;
        this.governance = governance;
        this.requireBundleForRun = requireBundleForRun;
        if (this.writeEnabled) {
            registerStageCodes();
        }
    }

    public void attachRun(ExecutionTraceScope.Handle handle) {
        if (!writeEnabled || handle == null || !StringUtils.hasText(handle.runId())) {
            return;
        }
        submit(() -> port.startRun(command(handle)));
    }

    public void recordSpan(
            ExecutionTraceScope.Handle handle, String stageCode, int sequence, boolean failed, String errorCode) {
        if (!writeEnabled || handle == null || !StringUtils.hasText(handle.runId())) {
            return;
        }
        submit(() -> {
            var context = port.startRun(command(handle));
            var span = port.startSpan(context, new StartSpanCommand(spanStage(stageCode), handle.spanId()));
            port.finishSpan(span, failed ? SpanOutcome.failed(errorCode) : SpanOutcome.succeeded());
        });
    }

    public void complete(ExecutionTraceScope.Handle handle, RunOutcome outcome) {
        if (!writeEnabled || handle == null || !StringUtils.hasText(handle.runId())) {
            return;
        }
        submit(() -> {
            var context = port.startRun(command(handle));
            boolean failed = outcome != null && "FAILED".equals(outcome.status());
            port.finishRun(
                    context,
                    failed
                            ? com.moonligh.consult.framework.runtime.execution.RunOutcome.failed(
                                    outcome.errorCode(), outcome.errorMessage())
                            : com.moonligh.consult.framework.runtime.execution.RunOutcome.succeeded());
        });
    }

    public void recordManifest(ExecutionTraceScope.Handle handle, PromptExecutionManifest manifest) {
        if (!writeEnabled || handle == null || manifest == null || !StringUtils.hasText(handle.runId())) {
            return;
        }
        submit(() -> {
            var context = port.startRun(command(handle));
            port.recordPromptManifest(
                    context,
                    new PromptManifestReceipt(
                            manifest.manifestHash(),
                            null,
                            "{\"nodePromptVersion\":\"" + escapeJson(manifest.nodePromptVersion()) + "\"}",
                            manifest.schemaHash(),
                            manifest.toolPolicyHash()));
        });
    }

    static String runStage(String nodeCode) {
        String code = StringUtils.hasText(nodeCode) ? nodeCode : "RUN";
        return code.startsWith("ANALYSIS_") ? code : "ANALYSIS_" + code;
    }

    static String spanStage(String stageCode) {
        String code = StringUtils.hasText(stageCode) ? stageCode : "SPAN";
        return code.startsWith("ANALYSIS_") ? code : "ANALYSIS_" + code;
    }

    static String mappingHash(String nodeCode, String status, int spanCount) {
        return runStage(nodeCode) + "|" + status + "|" + spanCount;
    }

    private void submit(Runnable task) {
        try {
            executor.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException observationFailure) {
                    log.warn("platform dual-write failed, queued for replay: {}", observationFailure.getMessage());
                    enqueue(task);
                }
            });
        } catch (RuntimeException observationFailure) {
            log.warn("platform dual-write submit failed, queued for replay: {}", observationFailure.getMessage());
            enqueue(task);
        }
    }

    private StartRunCommand command(ExecutionTraceScope.Handle handle) {
        return new StartRunCommand(
                aggregate(handle),
                runStage(handle.nodeCode()),
                freezeBundleId(handle),
                null,
                handle.runId(),
                null,
                handle.traceId(),
                handle.runId());
    }

    public String freezeBundleId(ExecutionTraceScope.Handle handle) {
        if (handle == null) {
            if (requireBundleForRun) {
                throw new ReleaseBundleRequiredException(null, AggregateTypes.CASE_ANALYSIS, null);
            }
            return null;
        }
        if (governance == null || !StringUtils.hasText(handle.runId())) {
            if (requireBundleForRun && !StringUtils.hasText(handle.releaseBundleId())) {
                throw new ReleaseBundleRequiredException(
                        aggregate(handle).tenantId(), AggregateTypes.CASE_ANALYSIS, handle.runId());
            }
            return handle.releaseBundleId();
        }
        if (StringUtils.hasText(handle.releaseBundleId())) {
            return handle.releaseBundleId();
        }
        try {
            String bundleId = governance
                    .freezeForRun(handle.runId(), aggregate(handle).tenantId(), AggregateTypes.CASE_ANALYSIS)
                    .map(ReleaseBundleRef::bundleId)
                    .orElse(null);
            if (!StringUtils.hasText(bundleId) && requireBundleForRun) {
                throw new ReleaseBundleRequiredException(
                        aggregate(handle).tenantId(), AggregateTypes.CASE_ANALYSIS, handle.runId());
            }
            return bundleId;
        } catch (ReleaseBundleRequiredException hardGate) {
            throw hardGate;
        } catch (RuntimeException observationFailure) {
            log.warn("platform freeze bundle failed: {}", observationFailure.getMessage());
            enqueue(() -> freezeBundleId(handle));
            if (requireBundleForRun) {
                throw new ReleaseBundleRequiredException(
                        aggregate(handle).tenantId(), AggregateTypes.CASE_ANALYSIS, handle.runId());
            }
            return null;
        }
    }

    int pendingOutbox() {
        return outbox.size();
    }

    public void replayOutbox() {
        int n = outbox.size();
        for (int i = 0; i < n; i++) {
            Runnable task = outbox.poll();
            if (task == null) {
                return;
            }
            submit(task);
        }
    }

    private void enqueue(Runnable task) {
        if (task != null) {
            outbox.add(task);
        }
    }

    private static AggregateRef aggregate(ExecutionTraceScope.Handle handle) {
        String tenant = StringUtils.hasText(handle.tenantId()) ? handle.tenantId() : "demo-tenant";
        String sessionId = StringUtils.hasText(handle.sessionId()) ? handle.sessionId() : handle.runId();
        return new AggregateRef(AggregateTypes.CASE_ANALYSIS, sessionId, tenant, handle.ownerId());
    }

    private static void registerStageCodes() {
        StageCodeRegistry.register("ANALYSIS_RUN");
        StageCodeRegistry.register("ANALYSIS_SPAN");
        for (int i = 1; i <= 11; i++) {
            StageCodeRegistry.register("ANALYSIS_P" + String.format("%02d", i));
        }
        for (String code : ExecutionSpanCatalog.ALL_STAGE_CODES) {
            StageCodeRegistry.register(spanStage(code));
        }
    }

    private static String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
