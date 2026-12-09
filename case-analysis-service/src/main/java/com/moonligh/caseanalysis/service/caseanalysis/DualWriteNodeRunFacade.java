package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.analysis.CaseNodeRun;
import com.moonligh.caseanalysis.analysis.CaseRunScheduler;
import com.moonligh.caseanalysis.analysis.NodeRunCommand;
import com.moonligh.caseanalysis.analysis.RunOutcome;
import com.moonligh.caseanalysis.analysis.execution.CaseAnalysisExecutionPlatformAdapter;
import com.moonligh.caseanalysis.analysis.execution.ExecutionTraceScope;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.execution.PromptExecutionManifestResolver;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 节点运行快照与统一执行事实双写。scheduler 为空时只写快照。
 */
public class DualWriteNodeRunFacade {

    private final CaseRunScheduler scheduler;
    private final ExecutionTraceScope traceScope;
    private final PromptExecutionManifestResolver manifests;
    private final CaseAnalysisExecutionPlatformAdapter platformAdapter;

    public DualWriteNodeRunFacade(CaseRunScheduler scheduler) {
        this(scheduler, null, null, null);
    }

    public DualWriteNodeRunFacade(
            CaseRunScheduler scheduler,
            ExecutionTraceScope traceScope,
            PromptExecutionManifestResolver manifests) {
        this(scheduler, traceScope, manifests, null);
    }

    public DualWriteNodeRunFacade(
            CaseRunScheduler scheduler,
            ExecutionTraceScope traceScope,
            PromptExecutionManifestResolver manifests,
            CaseAnalysisExecutionPlatformAdapter platformAdapter) {
        this.scheduler = scheduler;
        this.traceScope = traceScope;
        this.manifests = manifests;
        this.platformAdapter = platformAdapter;
    }

    public String startResultTab(CaseAnalysisSessionDocument doc, String nodeCode, String targetRef) {
        return startNode(doc, "RESULTS", nodeCode, "TAB", targetRef);
    }

    public String startNode(
            CaseAnalysisSessionDocument doc,
            String step,
            String nodeCode,
            String targetType,
            String targetRef) {
        String runId = enqueue(doc, nodeCode, targetType, targetRef);
        if (traceScope != null && runId != null) {
            traceScope.attachExistingRun(runId, nodeCode);
            freezeManifest(doc, nodeCode);
        }
        return CaseAnalysisNodeRunSupport.start(doc, step, nodeCode, targetRef, runId);
    }

    public void claim(String runId) {
        if (scheduler != null && runId != null) {
            scheduler.claim(runId, Duration.ofMinutes(20));
        }
        if (traceScope != null && runId != null) {
            // 保留已有 nodeCode；勿传 null，否则 STEP3 检索会变成 TOOL_POLICY_VIOLATION: node=null。
            String nodeCode = traceScope.current().nodeCode();
            if ((nodeCode == null || nodeCode.isBlank()) && scheduler != null) {
                nodeCode = scheduler.findByRunId(runId).map(CaseNodeRun::nodeCode).orElse(null);
            }
            traceScope.attachExistingRun(runId, nodeCode);
        }
    }

    public void heartbeat(String runId) {
        if (scheduler != null && runId != null) {
            scheduler.heartbeat(runId);
        }
    }

    public void succeed(CaseAnalysisSessionDocument doc, String runId, Map<String, Object> meta) {
        CaseAnalysisNodeRunSupport.succeed(doc, runId, meta);
        RunOutcome outcome = RunOutcome.succeeded(null, meta);
        if (scheduler != null && runId != null) {
            scheduler.complete(runId, outcome);
        }
        completePlatform(runId, outcome);
    }

    public void fail(CaseAnalysisSessionDocument doc, String runId, String errorCode, String message) {
        CaseAnalysisNodeRunSupport.fail(doc, runId, errorCode, message);
        RunOutcome outcome = RunOutcome.failed(errorCode, message);
        if (scheduler != null && runId != null) {
            scheduler.complete(runId, outcome);
        }
        completePlatform(runId, outcome);
    }

    public Optional<CaseNodeRun> findSchedulerRun(String runId) {
        return scheduler == null ? Optional.empty() : scheduler.findByRunId(runId);
    }

    static String factRevision(CaseAnalysisSessionDocument doc) {
        if (doc == null) {
            return "fact-v0";
        }
        Integer version = doc.getPendingResultVersion() != null ? doc.getPendingResultVersion() : doc.getResultVersion();
        return "fact-v" + (version == null ? 0 : version);
    }

    private String enqueue(CaseAnalysisSessionDocument doc, String nodeCode, String targetType, String targetRef) {
        if (scheduler == null || doc == null || doc.getSessionId() == null || doc.getSessionId().isBlank()) {
            return null;
        }
        ExecutionTraceScope.Handle handle = traceScope == null ? ExecutionTraceScope.Handle.empty() : traceScope.current();
        return scheduler.enqueue(new NodeRunCommand(
                doc.getSessionId(),
                nodeCode,
                targetType,
                targetRef,
                factRevision(doc),
                handle.runId(),
                handle.traceId(),
                handle.actionId(),
                handle.tenantId(),
                handle.ownerId()));
    }

    private void freezeManifest(CaseAnalysisSessionDocument doc, String nodeCode) {
        if (manifests == null || traceScope == null) {
            return;
        }
        String causeCode = doc.getOrganize() == null ? null : doc.getOrganize().getCauseCode();
        String causeName = doc.getOrganize() == null ? null : doc.getOrganize().getCauseOfAction();
        traceScope.inSpan("PROMPT_MANIFEST_RESOLVE", () -> {
            traceScope.recordManifest(manifests.resolve(nodeCode, causeCode, causeName, List.of()));
        });
    }

    private void completePlatform(String runId, RunOutcome outcome) {
        if (platformAdapter == null || runId == null) {
            return;
        }
        try {
            ExecutionTraceScope.Handle current =
                    traceScope == null ? ExecutionTraceScope.Handle.empty() : traceScope.current();
            String nodeCode = current.nodeCode();
            if ((nodeCode == null || nodeCode.isBlank()) && scheduler != null) {
                nodeCode = scheduler.findByRunId(runId).map(CaseNodeRun::nodeCode).orElse(null);
            }
            platformAdapter.complete(
                    new ExecutionTraceScope.Handle(
                            current.traceId(),
                            runId,
                            current.spanId(),
                            current.tenantId(),
                            current.ownerId(),
                            current.sessionId(),
                            current.actionId(),
                            current.action(),
                            current.sequence(),
                            nodeCode),
                    outcome);
        } catch (RuntimeException observationFailure) {
            // 平台双写不得覆盖快照或调度器终态。
        }
    }
}
